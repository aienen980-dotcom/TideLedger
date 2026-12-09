#!/usr/bin/env python3
"""Link the game's four GLES programs in a headless EGL context."""
from ctypes import CDLL, POINTER, byref, create_string_buffer, c_char_p, c_int, c_uint, c_void_p
from pathlib import Path
import os
import sys


def symbol(library, name, result, *arguments):
    function = getattr(library, name)
    function.argtypes = arguments
    function.restype = result
    return function


def attributes(*values):
    return (c_int * (len(values)+1))(*values, 0x3038)  # EGL_NONE


def context():
    os.environ.setdefault("EGL_PLATFORM", "surfaceless")
    egl = CDLL("libEGL.so.1")
    display = symbol(egl, "eglGetDisplay", c_void_p, c_void_p)(None)
    initialize = symbol(egl, "eglInitialize", c_uint, c_void_p, POINTER(c_int), POINTER(c_int))
    bind_api = symbol(egl, "eglBindAPI", c_uint, c_uint)
    if not display or not initialize(display, None, None) or not bind_api(0x30a0):
        raise RuntimeError("Could not initialize an EGL OpenGL ES display")
    choose_config = symbol(egl, "eglChooseConfig", c_uint, c_void_p, POINTER(c_int),
                           POINTER(c_void_p), c_int, POINTER(c_int))
    config, count = c_void_p(), c_int()
    if not choose_config(display, attributes(0x3033,1,0x3040,0x40), byref(config), 1, byref(count)) or not count.value:
        raise RuntimeError("No ES 3 pbuffer EGL configuration")
    create_surface = symbol(egl, "eglCreatePbufferSurface", c_void_p, c_void_p, c_void_p, POINTER(c_int))
    create_context = symbol(egl, "eglCreateContext", c_void_p, c_void_p, c_void_p, c_void_p, POINTER(c_int))
    surface = create_surface(display, config, attributes(0x3057,1,0x3056,1))
    renderer = create_context(display, config, None, attributes(0x3098,3))
    make_current = symbol(egl, "eglMakeCurrent", c_uint, c_void_p, c_void_p, c_void_p, c_void_p)
    if not surface or not renderer or not make_current(display, surface, surface, renderer):
        raise RuntimeError("Could not create an ES 3 context")


def assert_valid(gl, kind, handle, state, path):
    get_state = symbol(gl, "glGet"+kind+"iv", None, c_uint, c_uint, POINTER(c_int))
    passed = c_int()
    get_state(handle, state, byref(passed))
    if not passed.value:
        log = create_string_buffer(8192)
        get_log = symbol(gl, "glGet"+kind+"InfoLog", None, c_uint, c_int, POINTER(c_int), c_void_p)
        get_log(handle, len(log), None, log)
        raise ValueError(f"{path}\n{log.value.decode(errors='replace')}")


def validate(folder):
    context()
    gl = CDLL("libGLESv2.so.2")
    print(symbol(gl, "glGetString", c_char_p, c_uint)(0x1f02).decode())
    create_program = symbol(gl, "glCreateProgram", c_uint)
    create_shader = symbol(gl, "glCreateShader", c_uint, c_uint)
    load_shader = symbol(gl, "glShaderSource", None, c_uint, c_int, POINTER(c_char_p), POINTER(c_int))
    compile_shader = symbol(gl, "glCompileShader", None, c_uint)
    attach_shader = symbol(gl, "glAttachShader", None, c_uint, c_uint)
    link_program = symbol(gl, "glLinkProgram", None, c_uint)
    pairs=(("world","world"),("sky","sky"),("shadow","shadow"),("rain","rain"),
           ("post","bright"),("post","blur"),("post","composite"),("post","final"))
    for vertex,fragment in pairs:
        program = create_program()
        for suffix, stage in (("vert",0x8b31),("frag",0x8b30)):
            path = folder/f"{vertex if suffix=='vert' else fragment}.{suffix}"
            shader = create_shader(stage)
            source = (c_char_p * 1)(path.read_bytes())
            load_shader(shader, 1, source, None)
            compile_shader(shader)
            assert_valid(gl, "Shader", shader, 0x8b81, path)
            attach_shader(program, shader)
        link_program(program)
        assert_valid(gl, "Program", program, 0x8b82, vertex+"/"+fragment)
        print(f"PASS GLES compile/link {vertex}/{fragment}")


if __name__ == "__main__":
    try:
        validate(Path(sys.argv[1]))
    except (OSError, RuntimeError) as error:
        print(f"EGL validation unavailable: {error}", file=sys.stderr)
        sys.exit(2)
