#!/usr/bin/env python3
"""Shrinks the voices for phones. Usage: shrink-voice.py <Supertonic 3 onnx files> <BlueTTS onnx files> <output folder>

Supertonic's flow model, which does nearly all the work, multiplies in 8 bits (smaller and faster). The others only store their
weights in 8 bits and compute as before."""
import pathlib, sys
import numpy as np, onnx
from onnx import helper as H, numpy_helper as N
from onnxruntime.quantization import QuantType, quantize_dynamic

sup, blue, dst = map(pathlib.Path, sys.argv[1:4])
dst.mkdir(parents=True, exist_ok=True)

def pointwise_to_matmul(g):
    """1x1 convolutions hold most weights, and only MatMul has a fast 8-bit kernel."""
    weights = {t.name: t for t in g.initializer}
    out, n = [], 0
    for k in g.node:
        w = weights.get(k.input[1]) if k.op_type == "Conv" else None
        a = {x.name: H.get_attribute_value(x) for x in k.attribute} if w else {}
        if not w or list(w.dims[2:]) != [1] or a.get("group", 1) != 1 or a.get("strides", [1]) != [1] or any(a.get("pads", [0])):
            out.append(k); continue
        n += 1; p = f"pw{n}"
        g.initializer.append(N.from_array(N.to_array(w)[:, :, 0].T.copy(), p + "_w"))
        out.append(H.make_node("Transpose", [k.input[0]], [p + "_a"], perm=[0, 2, 1]))
        out.append(H.make_node("MatMul", [p + "_a", p + "_w"], [p + "_b"], name=p))
        last = p + "_b"
        if len(k.input) > 2:
            out.append(H.make_node("Add", [last, k.input[2]], [p + "_c"])); last = p + "_c"
        out.append(H.make_node("Transpose", [last], [k.output[0]], perm=[0, 2, 1]))
    del g.node[:]; g.node.extend(out)
    used = {i for k in g.node for i in k.input}
    keep = [t for t in g.initializer if t.name in used]
    del g.initializer[:]; g.initializer.extend(keep)

def store_in_8_bits(m):
    """Large weights become int8 with a scale per channel; ONNX Runtime turns them back into floats when it loads."""
    g, nodes = m.graph, []
    inits = {t.name: t for t in g.initializer}
    axis = {k.input[1]: 0 for k in g.node if k.op_type == "Conv"}
    for t in list(inits.values()):
        a = N.to_array(t)
        if a.dtype != np.float32 or a.size < 4096 or a.ndim < 2: continue
        ax = axis.get(t.name, a.ndim - 1)
        rest = tuple(i for i in range(a.ndim) if i != ax)
        scale = np.maximum(np.abs(a).max(axis=rest), 1e-9) / 127
        q = np.round(a / scale.reshape([-1 if i == ax else 1 for i in range(a.ndim)])).astype(np.int8)
        g.initializer.remove(t)
        g.initializer.extend([N.from_array(q, t.name + "_q"), N.from_array(scale.astype(np.float32), t.name + "_s")])
        nodes.append(H.make_node("DequantizeLinear", [t.name + "_q", t.name + "_s"], [t.name], axis=ax))
    old = list(g.node); del g.node[:]; g.node.extend(nodes + old)

for src, name in ((sup, "duration_predictor"), (sup, "text_encoder"), (sup, "vector_estimator"), (sup, "vocoder"), (blue, "text_encoder"), (blue, "vocoder")):
    m = onnx.load(src / f"{name}.onnx")
    out = dst / f"{'super' if src == sup else 'blue'}_{name}.onnx"
    if name == "vector_estimator":
        pointwise_to_matmul(m.graph)
        onnx.save(m, out)
        quantize_dynamic(out, out, per_channel=True, weight_type=QuantType.QInt8, op_types_to_quantize=["MatMul"], extra_options={"MatMulConstBOnly": True})
        m = onnx.load(out)
    store_in_8_bits(m)
    m.metadata_props.add(key="changes", value=f"Tirgo: weights of {'Supertone/supertonic-3' if src == sup else 'notmax123/BlueV3-onnx'} converted to 8 bits")
    onnx.save(m, out)
    print(out.name, round((src / f"{name}.onnx").stat().st_size / 1e6, 1), "->", round(out.stat().st_size / 1e6, 1), "MB")
