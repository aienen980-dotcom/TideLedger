#!/usr/bin/env python3
"""Host-side check for the 0.21.0 post chain.

Renders a synthetic HDR scene twice through the real game shaders:
  before = the old inline tone mapping (neutral composite, no FXAA)
  after  = bloom + grade + contact shadows + light shafts + FXAA + sharpen
Outputs PNGs and a small statistics report so visual changes can be reviewed
without a device. This tool is not part of the APK.
"""
from ctypes import CDLL, POINTER, byref, c_char_p, c_float, c_int, c_uint, c_void_p, create_string_buffer
from pathlib import Path
import os
import struct
import sys

SHADERS = Path(__file__).resolve().parents[3] / "assets" / "shaders"
OUT = Path(__file__).resolve().parent / "out"
WIDTH, HEIGHT = 960, 540

# --- EGL / GLES bindings -----------------------------------------------------

def bind(library, name, result, *arguments):
    function = getattr(library, name)
    function.argtypes = arguments
    function.restype = result
    return function


def egl_context():
    os.environ.setdefault("EGL_PLATFORM", "surfaceless")
    egl = CDLL("libEGL.so.1")
    display = bind(egl, "eglGetDisplay", c_void_p, c_void_p)(None)
    initialize = bind(egl, "eglInitialize", c_uint, c_void_p, POINTER(c_int), POINTER(c_int))
    bind_api = bind(egl, "eglBindAPI", c_uint, c_uint)
    if not display or not initialize(display, None, None) or not bind_api(0x30A0):
        raise RuntimeError("no EGL display")
    attributes = (c_int * 5)(0x3033, 1, 0x3040, 0x40, 0x3038)   # SURFACE_TYPE=PBUFFER, RENDERABLE_TYPE=ES3
    config, count = c_void_p(), c_int()
    choose = bind(egl, "eglChooseConfig", c_uint, c_void_p, POINTER(c_int), POINTER(c_void_p), c_int, POINTER(c_int))
    if not choose(display, attributes, byref(config), 1, byref(count)) or not count.value:
        raise RuntimeError("no ES3 config")
    create_surface = bind(egl, "eglCreatePbufferSurface", c_void_p, c_void_p, c_void_p, POINTER(c_int))
    surface = create_surface(display, config, (c_int * 5)(0x3057, 64, 0x3056, 64, 0x3038))
    create_context = bind(egl, "eglCreateContext", c_void_p, c_void_p, c_void_p, c_void_p, POINTER(c_int))
    context = create_context(display, config, None, (c_int * 3)(0x3098, 3, 0x3038))
    make_current = bind(egl, "eglMakeCurrent", c_uint, c_void_p, c_void_p, c_void_p, c_void_p)
    if not surface or not context or not make_current(display, surface, surface, context):
        raise RuntimeError("no ES3 context")


EGL_DONE = False


def gl():
    global EGL_DONE
    if not EGL_DONE:
        egl_context()
        EGL_DONE = True
    return CDLL("libGLESv2.so.2")


def compile_program(vertex, fragment, label):
    glx = gl()
    create_shader = bind(glx, "glCreateShader", c_uint, c_uint)
    shader_source = bind(glx, "glShaderSource", None, c_uint, c_int, POINTER(c_char_p), POINTER(c_int))
    compile_shader = bind(glx, "glCompileShader", None, c_uint)
    get_status = bind(glx, "glGetShaderiv", None, c_uint, c_uint, POINTER(c_int))
    get_log = bind(glx, "glGetShaderInfoLog", None, c_uint, c_int, POINTER(c_int), c_void_p)
    create_program = bind(glx, "glCreateProgram", c_uint)
    attach = bind(glx, "glAttachShader", None, c_uint, c_uint)
    link = bind(glx, "glLinkProgram", None, c_uint)
    get_program_status = bind(glx, "glGetProgramiv", None, c_uint, c_uint, POINTER(c_int))
    get_program_log = bind(glx, "glGetProgramInfoLog", None, c_uint, c_int, POINTER(c_int), c_void_p)
    program = create_program()
    for source, kind in ((vertex, 0x8B31), (fragment, 0x8B30)):
        shader = create_shader(kind)
        data = source.encode()
        shader_source(shader, 1, (c_char_p * 1)(data), None)
        compile_shader(shader)
        status = c_int()
        get_status(shader, 0x8B81, byref(status))
        if not status.value:
            log = create_string_buffer(8192)
            get_log(shader, 8192, None, log)
            raise RuntimeError(label + ": " + log.value.decode(errors="replace"))
        attach(program, shader)
    link(program)
    status = c_int()
    get_program_status(program, 0x8B82, byref(status))
    if not status.value:
        log = create_string_buffer(8192)
        get_program_log(program, 8192, None, log)
        raise RuntimeError(label + " link: " + log.value.decode(errors="replace"))
    return program


class Gl:
    def __init__(self):
        self.x = gl()
        self.gen_textures = bind(self.x, "glGenTextures", None, c_int, POINTER(c_uint))
        self.bind_texture = bind(self.x, "glBindTexture", None, c_uint, c_uint)
        self.tex_image = bind(self.x, "glTexImage2D", None, c_uint, c_int, c_int, c_int, c_int,
                              c_int, c_uint, c_uint, c_void_p)
        self.tex_param = bind(self.x, "glTexParameteri", None, c_uint, c_uint, c_int)
        self.active_texture = bind(self.x, "glActiveTexture", None, c_uint)
        self.gen_framebuffers = bind(self.x, "glGenFramebuffers", None, c_int, POINTER(c_uint))
        self.bind_framebuffer = bind(self.x, "glBindFramebuffer", None, c_uint, c_uint)
        self.framebuffer_texture = bind(self.x, "glFramebufferTexture2D", None, c_uint, c_uint, c_uint, c_uint, c_int)
        self.check_framebuffer = bind(self.x, "glCheckFramebufferStatus", c_uint, c_uint)
        self.viewport = bind(self.x, "glViewport", None, c_int, c_int, c_int, c_int)
        self.clear = bind(self.x, "glClear", None, c_uint)
        self.clear_color = bind(self.x, "glClearColor", None, c_float, c_float, c_float, c_float)
        self.enable = bind(self.x, "glEnable", None, c_uint)
        self.disable = bind(self.x, "glDisable", None, c_uint)
        self.use_program = bind(self.x, "glUseProgram", None, c_uint)
        self.get_uniform = bind(self.x, "glGetUniformLocation", c_int, c_uint, c_char_p)
        self.uniform_1i = bind(self.x, "glUniform1i", None, c_int, c_int)
        self.uniform_1f = bind(self.x, "glUniform1f", None, c_int, c_float)
        self.uniform_2f = bind(self.x, "glUniform2f", None, c_int, c_float, c_float)
        self.draw_arrays = bind(self.x, "glDrawArrays", None, c_uint, c_int, c_int)
        self.gen_vertex_arrays = bind(self.x, "glGenVertexArrays", None, c_int, POINTER(c_uint))
        self.bind_vertex_array = bind(self.x, "glBindVertexArray", None, c_uint)
        self.read_pixels = bind(self.x, "glReadPixels", None, c_int, c_int, c_int, c_int,
                                c_uint, c_uint, c_void_p)
        self.finish = bind(self.x, "glFinish", None)
        self.pixel_store = bind(self.x, "glPixelStorei", None, c_uint, c_int)
        self.get_string = bind(self.x, "glGetString", c_char_p, c_uint)
        vao = c_uint()
        self.gen_vertex_arrays(1, byref(vao))
        self.bind_vertex_array(vao.value)
        self.pixel_store(0x0CF5, 1)
        self.pixel_store(0x0D05, 1)

    def uniform(self, program, name):
        return self.get_uniform(program, name.encode())

    def texture(self, internal, fmt, kind, w, h):
        texture = c_uint()
        self.gen_textures(1, byref(texture))
        self.bind_texture(0x0DE1, texture.value)
        self.tex_image(0x0DE1, 0, internal, w, h, 0, fmt, kind, None)
        self.tex_param(0x0DE1, 0x2801, 0x2601)
        self.tex_param(0x0DE1, 0x2800, 0x2601)
        self.tex_param(0x0DE1, 0x2802, 0x812F)
        self.tex_param(0x0DE1, 0x2803, 0x812F)
        self.bind_texture(0x0DE1, 0)
        return texture.value

    def depth_texture(self, w, h):
        texture = c_uint()
        self.gen_textures(1, byref(texture))
        self.bind_texture(0x0DE1, texture.value)
        self.tex_image(0x0DE1, 0, 0x81A6, w, h, 0, 0x1902, 0x1405, None)
        self.tex_param(0x0DE1, 0x2801, 0x2600)
        self.tex_param(0x0DE1, 0x2800, 0x2600)
        self.tex_param(0x0DE1, 0x2802, 0x812F)
        self.tex_param(0x0DE1, 0x2803, 0x812F)
        self.bind_texture(0x0DE1, 0)
        return texture.value

    def framebuffer(self, color, depth=None):
        fbo = c_uint()
        self.gen_framebuffers(1, byref(fbo))
        self.bind_framebuffer(0x8D40, fbo.value)
        if color:
            self.framebuffer_texture(0x8D40, 0x8CE0, 0x0DE1, color, 0)
        if depth:
            self.framebuffer_texture(0x8D40, 0x8D00, 0x0DE1, depth, 0)
        status = self.check_framebuffer(0x8D40)
        self.bind_framebuffer(0x8D40, 0)
        return fbo.value if status == 0x8CD5 else 0

    def bind(self, program, unit, texture, name):
        self.active_texture(0x84C0 + unit)
        self.bind_texture(0x0DE1, texture)
        self.uniform_1i(self.uniform(program, name), unit)

    def draw(self):
        self.draw_arrays(0x0004, 0, 3)

    def read_rgb(self, fbo, w, h):
        pixel = bytearray(w * h * 4)
        self.bind_framebuffer(0x8D40, fbo)
        self.read_pixels(0, 0, w, h, 0x1908, 0x1401, (c_ubyte * len(pixel)).from_buffer(pixel))
        self.bind_framebuffer(0x8D40, 0)
        rows = [pixel[y * w * 4:(y + 1) * w * 4] for y in range(h)]
        rows.reverse()
        return b"".join(rows)


from ctypes import c_ubyte


SCENE_SHADER = """#version 300 es
precision highp float;
in vec2 vUv;
layout(location=0) out vec4 pixel;
uniform int uScene;
float hash(vec2 p){return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);}
void main(){
    vec2 uv=vUv;
    vec3 color=vec3(0.0);
    float depth=0.97;
    if(uScene==0){
        // Dusk yard: cold haze, dark wet asphalt, two practical lamps behind a fence.
        vec3 sky=mix(vec3(.07,.12,.17),vec3(.30,.37,.42),pow(uv.y,1.35));
        float glow=pow(max(0.0,dot(normalize(vec3((uv.x-.66)*1.7,uv.y-.42,0.0)),vec3(0.,1.,0.))),7.0);
        color=sky+vec3(1.5,.95,.52)*glow;
        float horizon=.35;
        if(uv.y<horizon){
            float t=(horizon-uv.y)/max(.001,horizon);
            vec3 ground=mix(vec3(.032,.040,.046),vec3(.010,.015,.018),t);
            ground+=vec3(.20,.24,.27)*pow(fract(uv.x*17.0+t*2.3),13.0)*(1.0-t)*.7;
            ground+=vec3(.75,.52,.26)*smoothstep(.38,0.0,length((uv-vec2(.28,.14))*vec2(2.6,1.8)))*.55;
            ground+=vec3(.12,.30,.32)*smoothstep(.25,0.0,length((uv-vec2(.58,.10))*vec2(3.0,1.6)))*.5;
            color=ground;
            depth=.995;
        }
        if(uv.x>.05&&uv.x<.36&&uv.y>.35&&uv.y<.66){ color=mix(color,vec3(.045,.050,.055),.94); depth=.70; }
        if(uv.x>.55&&uv.x<.97&&uv.y>.35&&uv.y<.60){ color=mix(color,vec3(.055,.058,.062),.92); depth=.74; }
        if(uv.x>.40&&uv.x<.62&&uv.y>.40&&uv.y<.43){ color=mix(color,vec3(.085,.09,.095),.7); depth=.80; }
        if(uv.x>.42&&uv.x<.52&&uv.y>.28&&uv.y<.42){ color=mix(color,vec3(.020,.024,.028),.9); depth=.55; }
        color+=vec3(3.1,1.7,.62)*exp(-pow(length((uv-vec2(.17,.53))*vec2(19.,19.)),1.3));
        color+=vec3(1.4,1.8,2.6)*exp(-pow(length((uv-vec2(.80,.47))*vec2(23.,23.)),1.2));
        color+=vec3(.9,.62,.32)*exp(-pow(length((uv-vec2(.66,.58))*vec2(15.,15.)),1.5))*.8;
        color+=vec3(.5,.6,.7)*hash(floor(uv*vec2(700.,340.)))*.03;
    }else{
        // Indoor service bay: two warm/cold practical lights, dark doorway, wet floor sheen.
        color=mix(vec3(.018,.022,.026),vec3(.052,.058,.064),uv.y);
        float lampA=exp(-pow(length((uv-vec2(.26,.76))*vec2(8.,7.)),1.5));
        float lampB=exp(-pow(length((uv-vec2(.74,.70))*vec2(11.,8.)),1.7));
        color+=vec3(2.8,1.8,.9)*lampA+vec3(1.1,1.5,1.9)*lampB;
        if(uv.x>.44&&uv.x<.56&&uv.y<.52){ color=mix(color,vec3(.016,.018,.020),.92); depth=.45; }
        color+=vec3(.42,.55,.66)*exp(-pow(length((uv-vec2(.52,.18))*vec2(5.,4.)),2.0))*.55;
        if(uv.x>.05&&uv.x<.20&&uv.y<.95){ color=mix(color,vec3(.03,.032,.035),.85); depth=.65; }
        color+=vec3(.6,.5,.35)*hash(floor(uv*vec2(600.,320.)))*.035;
    }
    pixel=vec4(color,1.0);
    gl_FragDepth=depth;
}
"""


def load(name):
    return (SHADERS / name).read_text()


def srgb_to_png_pixel(data, w, h, path):
    from PIL import Image
    image = Image.frombytes("RGBA", (w, h), data)
    image.save(path)
    return image


def stats(image):
    from PIL import Image
    luminance = []
    for r, g, b in image.convert("RGB").getdata():
        luminance.append(.2126 * r + .7152 * g + .0722 * b)
    mean = sum(luminance) / len(luminance)
    var = sum((value - mean) ** 2 for value in luminance) / len(luminance)
    shadows = sum(1 for value in luminance if value < 38) / len(luminance)
    highlights = sum(1 for value in luminance if value > 205) / len(luminance)
    return mean, var ** .5, shadows, highlights


def render_scene(glx, scene_program, scene, width, height):
    color = glx.texture(0x881A, 0x1908, 0x140B, width, height)      # RGBA16F
    depth = glx.depth_texture(width, height)
    fbo = glx.framebuffer(color, depth)
    if fbo == 0:
        color = glx.texture(0x8058, 0x1908, 0x1401, width, height)  # RGBA8 fallback
        fbo = glx.framebuffer(color, depth)
        if fbo == 0:
            raise RuntimeError("scene framebuffer incomplete")
    glx.bind_framebuffer(0x8D40, fbo)
    glx.viewport(0, 0, width, height)
    glx.disable(0x0B71)
    glx.use_program(scene_program)
    glx.uniform_1i(glx.uniform(scene_program, "uScene"), scene)
    glx.draw()
    glx.bind_framebuffer(0x8D40, 0)
    return color, depth


def run_chain(glx, programs, scene_color, scene_depth, width, height, after):
    half_w, half_h = width // 2, height // 2
    black = glx.texture(0x8058, 0x1908, 0x1401, 1, 1)
    bloom_a = glx.texture(0x8058, 0x1908, 0x1401, half_w, half_h)
    bloom_b = glx.texture(0x8058, 0x1908, 0x1401, half_w, half_h)
    bloom_a_fbo = glx.framebuffer(bloom_a)
    bloom_b_fbo = glx.framebuffer(bloom_b)
    ldr = glx.texture(0x8058, 0x1908, 0x1401, width, height)
    ldr_fbo = glx.framebuffer(ldr)
    final = glx.texture(0x8058, 0x1908, 0x1401, width, height)
    final_fbo = glx.framebuffer(final)
    bright, blur, composite, final_pass = programs
    glx.disable(0x0B71)

    if after:
        glx.bind_framebuffer(0x8D40, bloom_a_fbo)
        glx.viewport(0, 0, half_w, half_h)
        glx.use_program(bright)
        glx.bind(bright, 0, scene_color, "uScene")
        glx.uniform_2f(glx.uniform(bright, "uTexel"), 1.0 / width, 1.0 / height)
        glx.uniform_1f(glx.uniform(bright, "uThreshold"), 1.0)
        glx.uniform_1f(glx.uniform(bright, "uKnee"), 0.6)
        glx.draw()
        glx.bind_framebuffer(0x8D40, bloom_b_fbo)
        glx.use_program(blur)
        glx.bind(blur, 0, bloom_a, "uSource")
        glx.uniform_2f(glx.uniform(blur, "uDirection"), 1.0 / half_w, 0.0)
        glx.draw()
        glx.bind_framebuffer(0x8D40, bloom_a_fbo)
        glx.bind(blur, 0, bloom_b, "uSource")
        glx.uniform_2f(glx.uniform(blur, "uDirection"), 0.0, 1.0 / half_h)
        glx.draw()

    glx.bind_framebuffer(0x8D40, ldr_fbo)
    glx.viewport(0, 0, width, height)
    glx.use_program(composite)
    glx.bind(composite, 0, scene_color, "uScene")
    glx.bind(composite, 1, bloom_a if after else black, "uBloom")
    glx.bind(composite, 2, scene_depth, "uDepth")
    glx.uniform_2f(glx.uniform(composite, "uTexel"), 1.0 / width, 1.0 / height)
    sun = (0.66, 0.70) if after else (-1.0, -1.0)
    glx.uniform_2f(glx.uniform(composite, "uSunScreen"), sun[0], sun[1])
    glx.uniform_1f(glx.uniform(composite, "uBloomStrength"), 0.95 if after else 0.0)
    glx.uniform_1f(glx.uniform(composite, "uVignette"), 0.24 if after else 0.0)
    glx.uniform_1f(glx.uniform(composite, "uGrain"), 0.012 if after else 0.0)
    glx.uniform_1f(glx.uniform(composite, "uTime"), 7.0)
    glx.uniform_1f(glx.uniform(composite, "uAO"), 0.60 if after else 0.0)
    glx.uniform_1f(glx.uniform(composite, "uGodRay"), 0.60 if after else 0.0)
    glx.uniform_1f(glx.uniform(composite, "uSat"), 0.80 if after else 1.0)
    glx.uniform_1f(glx.uniform(composite, "uContrast"), 1.16 if after else 1.0)
    glx.uniform_1f(glx.uniform(composite, "uCool"), 0.62 if after else 0.0)
    glx.uniform_1f(glx.uniform(composite, "uLevel"), 0.86 if after else 1.0)
    glx.draw()

    if after:
        glx.bind_framebuffer(0x8D40, final_fbo)
        glx.use_program(final_pass)
        glx.bind(final_pass, 0, ldr, "uLdr")
        glx.uniform_2f(glx.uniform(final_pass, "uTexel"), 1.0 / width, 1.0 / height)
        glx.uniform_1f(glx.uniform(final_pass, "uSharpen"), 0.18 if after else 0.0)
        glx.uniform_1f(glx.uniform(final_pass, "uChroma"), 0.0018 if after else 0.0)
        glx.draw()
        glx.finish()
        return glx.read_rgb(final_fbo, width, height)

    glx.finish()
    return glx.read_rgb(ldr_fbo, width, height)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    glx = Gl()
    print("GLES", glx.get_string(0x1F02).decode())
    post_vert = load("post.vert")
    scene_program = compile_program(post_vert, SCENE_SHADER, "scene")
    bright = compile_program(post_vert, load("bright.frag"), "bright")
    blur = compile_program(post_vert, load("blur.frag"), "blur")
    composite = compile_program(post_vert, load("composite.frag"), "composite")
    final_pass = compile_program(post_vert, load("final.frag"), "final")

    from PIL import Image, ImageDraw
    report = []
    for scene, name, label in ((0, "dusk", "DUSK YARD"), (1, "bay", "INDOOR BAY")):
        color, depth = render_scene(glx, scene_program, scene, WIDTH, HEIGHT)
        before = run_chain(glx, (bright, blur, composite, final_pass), color, depth, WIDTH, HEIGHT, False)
        after = run_chain(glx, (bright, blur, composite, final_pass), color, depth, WIDTH, HEIGHT, True)
        before_image = srgb_to_png_pixel(before, WIDTH, HEIGHT, OUT / f"{name}-before.png")
        after_image = srgb_to_png_pixel(after, WIDTH, HEIGHT, OUT / f"{name}-after.png")
        before_stats = stats(before_image)
        after_stats = stats(after_image)
        report.append(f"{name}: mean {before_stats[0]:.1f}->{after_stats[0]:.1f}, "
                      f"contrast {before_stats[1]:.1f}->{after_stats[1]:.1f}, "
                      f"shadow {before_stats[2]*100:.1f}%->{after_stats[2]*100:.1f}%, "
                      f"highlight {before_stats[3]*100:.1f}%->{after_stats[3]*100:.1f}%")
        sheet = Image.new("RGB", (WIDTH * 2 + 24, HEIGHT + 64), (10, 16, 20))
        sheet.paste(before_image.convert("RGB"), (8, 48))
        sheet.paste(after_image.convert("RGB"), (WIDTH + 16, 48))
        draw = ImageDraw.Draw(sheet)
        try:
            from PIL import ImageFont
            font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 22)
        except Exception:
            font = None
        draw.text((10, 12), f"{label}  BEFORE  (inline tone map)", fill=(150, 170, 170), font=font)
        draw.text((WIDTH + 18, 12), "AFTER  (bloom + grade + contact shadow + god rays + FXAA)",
                  fill=(120, 210, 190), font=font)
        sheet.save(OUT / f"{name}-compare.png")
        print(f"PASS {name}: before -> {OUT/f'{name}-before.png'}")

    (OUT / "post-stats.txt").write_text("\n".join(report) + "\n", encoding="utf-8")
    print("\n".join(report))
    print(f"PASS post preview images in {OUT}")


if __name__ == "__main__":
    try:
        main()
    except (OSError, RuntimeError) as error:
        print("post preview failed:", error, file=sys.stderr)
        sys.exit(2)
