package com.enrp.launcher.utils

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20

object GpuInfoUtil {

    fun getGpuTextureFormat(): String {
        val eglDisplay = EGL14.eglGetDisplay(0)
        val version = IntArray(2)
        EGL14.eglInitialize(eglDisplay, version, 0, version, 1)

        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        EGL14.eglChooseConfig(
            eglDisplay,
            intArrayOf(12351, 12430, 12329, 0, 12352, 4, 12344),
            0,
            configs,
            0,
            1,
            numConfigs,
            0
        )

        val eglContext = EGL14.eglCreateContext(
            eglDisplay,
            configs[0],
            EGL14.EGL_NO_CONTEXT,
            intArrayOf(12440, 2, 12344),
            0
        )

        val eglSurface = EGL14.eglCreatePbufferSurface(
            eglDisplay,
            configs[0],
            intArrayOf(12375, 1, 12374, 1, 12344),
            0
        )

        EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)

        val renderer = GLES20.glGetString(GLES20.GL_RENDERER)
        val glVersion = GLES20.glGetString(GLES20.GL_VERSION)
        val extensions = GLES20.glGetString(GLES20.GL_EXTENSIONS)

        val formats = mutableListOf<String>()

        if (extensions != null) {
            when {
                extensions.contains("GL_IMG_texture_compression_pvrtc") -> {
                    formats.add("pvr")
                }
                extensions.contains("GL_EXT_texture_compression_dxt1") ||
                        extensions.contains("GL_EXT_texture_compression_s3tc") ||
                        extensions.contains("GL_AMD_compressed_ATC_texture") -> {
                    formats.add("dxt")
                }
                else -> {
                    formats.add("etc")
                }
            }
        }

        EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(eglDisplay, eglSurface)
        EGL14.eglDestroyContext(eglDisplay, eglContext)
        EGL14.eglTerminate(eglDisplay)

        val result = formats.joinToString(", ")
        println("Renderer: $renderer\nOpenGL ES Version: $glVersion | Supported Formats: $result")
        return result
    }
}