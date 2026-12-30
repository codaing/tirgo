import { useReducedMotion } from 'motion/react'
import { type RefObject, useEffect, useRef } from 'react'

// The app's orb (android/.../ui/Orb.kt), so large that only its top fits on the screen.
const vertex = 'attribute vec2 at; void main() { gl_Position = vec4(at, 0., 1.); }'
const fragment = `
precision highp float;
uniform vec2 size;
uniform float radius, top, time, level;
uniform vec3 a, b, c;
void main() {
  vec2 p = vec2(gl_FragCoord.x - size.x * .5, size.y - gl_FragCoord.y - top - radius);
  float r = length(p) / radius, angle = atan(p.y, p.x);
  float R = 1. + level * .035 + (.002 + level * .007) * sin(angle * 9. + time * 1.3) + (.0015 + level * .005) * sin(angle * 15. - time * 1.9);
  vec2 q = p / min(radius, size.x * .62) * 1.15;
  for (int i = 1; i < 5; i++) q += (.46 / float(i)) * sin(q.yx * (1.5 + float(i)) + time * vec2(.41, .57) + float(i) * 1.9);
  float f = .5 + .5 * sin(q.x * 1.7 + q.y * 1.1);
  float g = .5 + .5 * sin(q.y * 2.1 - q.x * .8 + time * .3);
  vec3 col = mix(a, b, smoothstep(.1, .8, f));
  col = mix(col, c, smoothstep(.4, 1., g) * .9);
  float depth = (R - r) * radius;                                   // pixels below the edge
  float unit = size.y;
  col = mix(col, vec3(1.), .55 * exp(-depth / (unit * .022)) + .16 * exp(-depth / (unit * .12))); // light on the rim
  float edge = 1.2 / radius;
  float body = 1. - smoothstep(R - edge, R + edge, r);
  float out_ = max(-depth, 0.);
  float glow = ((.34 + .4 * level) * exp(-out_ / (unit * .06)) + .12 * exp(-out_ / (unit * .22))) * (1. - body);
  float rise = smoothstep(0., .9, (size.y - gl_FragCoord.y) / max(top, 1.));
  glow *= rise;                        // gone before the canvas ends
  float grain = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - .5;
  gl_FragColor = vec4(clamp(col + grain * .022, 0., 1.) * body + b * glow, body + glow);
}`

const rgb = (hex: number) => [(hex >> 16) / 255, ((hex >> 8) & 255) / 255, (hex & 255) / 255]
// deeper than in the app: white text lies on them
const moods = {
  they: [0x5f88ff, 0x3a5cf2, 0x2a1b8c].flatMap(rgb),
  you: [0xf4703f, 0xe0432f, 0x9a1a5e].flatMap(rgb),
}
export type Mood = keyof typeof moods

/** `top`: where the orb begins, as a share of the height. */
export function Horizon({ mood, level, top = 0.14 }: { mood: Mood; level?: RefObject<number>; top?: number }) {
  const canvas = useRef<HTMLCanvasElement>(null)
  const target = useRef(moods[mood])
  target.current = moods[mood]
  const still = useReducedMotion()

  useEffect(() => {
    const el = canvas.current!
    const gl = el.getContext('webgl', { premultipliedAlpha: true, powerPreference: 'low-power' })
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
    const at = gl.getAttribLocation(program, 'at')
    gl.enableVertexAttribArray(at)
    gl.vertexAttribPointer(at, 2, gl.FLOAT, false, 0, 0)
    const u = Object.fromEntries(['size', 'radius', 'top', 'time', 'level', 'a', 'b', 'c'].map((n) => [n, gl.getUniformLocation(program, n)]))

    let frame = 0
    let last = performance.now()
    let time = 4
    let loud = 0
    const color = [...target.current]
    const draw = (now: number) => {
      const dt = Math.min(0.05, (now - last) / 1000)
      last = now
      loud += ((level?.current ?? 0) - loud) * (1 - Math.exp(-dt * 9))
      if (!still) time += dt * (0.5 + 1.5 * loud) // a louder voice stirs it faster
      for (let i = 0; i < 9; i++) color[i] += (target.current[i] - color[i]) * (1 - Math.exp(-dt * 5))
      const scale = Math.min(1.5, devicePixelRatio)
      const width = Math.round(el.clientWidth * scale)
      const height = Math.round(el.clientHeight * scale)
      if (el.width !== width || el.height !== height) { el.width = width; el.height = height }
      gl.viewport(0, 0, width, height)
      gl.uniform2f(u.size, width, height)
      gl.uniform1f(u.radius, Math.max(width * 0.62, height * 0.68))
      gl.uniform1f(u.top, height * top)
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
  }, [level, still, top])

  return <canvas ref={canvas} className="horizon" aria-hidden />
}
