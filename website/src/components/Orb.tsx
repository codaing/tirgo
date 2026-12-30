import { useReducedMotion } from 'motion/react'
import { type RefObject, useEffect, useRef } from 'react'

// The app's own shader (android/.../ui/Orb.kt), in GLSL.
const vertex = 'attribute vec2 at; void main() { gl_Position = vec4(at, 0., 1.); }'
const fragment = `
precision highp float;
uniform float size, time, level;
uniform vec3 a, b, c;
void main() {
  vec2 uv = (gl_FragCoord.xy - size * .5) / (size * .5);
  uv.y = -uv.y;
  float r = length(uv), angle = atan(uv.y, uv.x);
  float R = .66 + level * .13 + (.004 + level * .02) * sin(angle * 3. + time * 1.7) + (.003 + level * .014) * sin(angle * 5. - time * 2.3);
  vec2 q = uv * 1.25;
  for (int i = 1; i < 4; i++) q += (.42 / float(i)) * sin(q.yx * (1.6 + float(i)) + time * vec2(.61, .83) + float(i) * 1.9);
  float f = .5 + .5 * sin(q.x * 1.7 + q.y * 1.1);
  float g = .5 + .5 * sin(q.y * 2.1 - q.x * .8 + time * .3);
  vec3 col = mix(a, b, smoothstep(.15, .85, f));
  col = mix(col, c, smoothstep(.45, 1., g) * .85);
  col *= 1. - .28 * smoothstep(.55, 1., r / R);
  vec2 light = uv - vec2(-.20, -.30);
  col += .13 * exp(-6. * dot(light, light));
  float edge = 3. / size;
  float body = 1. - smoothstep(R - edge, R + edge, r);
  float glow = (.10 + .35 * level) * exp(-max(r - R, 0.) * 11.) * (1. - smoothstep(.8, 1., r)) * (1. - body);
  gl_FragColor = vec4(clamp(col, 0., 1.) * body + b * glow, body + glow);
}`

const rgb = (hex: number) => [(hex >> 16) / 255, ((hex >> 8) & 255) / 255, (hex & 255) / 255]
const moods = {
  they: [0xb9d3ff, 0x4a74ff, 0x3a2ba0].flatMap(rgb),
  you: [0xffd0b5, 0xff6f47, 0xc22a6a].flatMap(rgb),
}
export type Mood = keyof typeof moods

export function Orb({ mood, level }: { mood: Mood; level: RefObject<number> }) {
  const canvas = useRef<HTMLCanvasElement>(null)
  const target = useRef(moods[mood])
  target.current = moods[mood]
  const still = useReducedMotion()

  useEffect(() => {
    const el = canvas.current!
    const gl = el.getContext('webgl', { premultipliedAlpha: true })
    if (!gl) return
    const program = gl.createProgram()
    for (const [type, code] of [[gl.VERTEX_SHADER, vertex], [gl.FRAGMENT_SHADER, fragment]] as const) {
      const shader = gl.createShader(type)!
      gl.shaderSource(shader, code)
      gl.compileShader(shader)
      gl.attachShader(program, shader)
    }
    gl.linkProgram(program)
    gl.useProgram(program)
    gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer())
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW)
    gl.enableVertexAttribArray(0)
    gl.bindAttribLocation(program, 0, 'at')
    gl.vertexAttribPointer(gl.getAttribLocation(program, 'at'), 2, gl.FLOAT, false, 0, 0)
    const at = (name: string) => gl.getUniformLocation(program, name)
    const u = { size: at('size'), time: at('time'), level: at('level'), a: at('a'), b: at('b'), c: at('c') }

    let frame = 0
    let last = performance.now()
    let time = 2
    let loud = 0
    const color = [...target.current]
    const draw = (now: number) => {
      const dt = Math.min(0.05, (now - last) / 1000)
      last = now
      loud += (level.current - loud) * (1 - Math.exp(-dt * 12))
      if (!still) time += dt * (0.55 + 2.2 * loud) // a louder voice stirs it faster
      for (let i = 0; i < 9; i++) color[i] += (target.current[i] - color[i]) * (1 - Math.exp(-dt * 7))
      const size = Math.round(el.clientWidth * Math.min(2, devicePixelRatio))
      if (el.width !== size) el.width = el.height = size
      gl.viewport(0, 0, size, size)
      gl.uniform1f(u.size, size)
      gl.uniform1f(u.time, time)
      gl.uniform1f(u.level, still ? 0 : loud)
      gl.uniform3fv(u.a, color.slice(0, 3))
      gl.uniform3fv(u.b, color.slice(3, 6))
      gl.uniform3fv(u.c, color.slice(6, 9))
      gl.drawArrays(gl.TRIANGLES, 0, 3)
      frame = requestAnimationFrame(draw)
    }
    // nothing to draw while it is scrolled away
    const seen = new IntersectionObserver(([e]) => {
      cancelAnimationFrame(frame)
      if (e.isIntersecting) { last = performance.now(); frame = requestAnimationFrame(draw) }
    })
    seen.observe(el)
    return () => { seen.disconnect(); cancelAnimationFrame(frame) }
  }, [level, still])

  return <canvas ref={canvas} className="orb-canvas" aria-hidden />
}
