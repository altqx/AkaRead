package app.akaread.util.system

import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import kotlin.math.max

class GLUtil private constructor() {
    companion object {
        private const val IMAGE_MAX_BITMAP_DIMENSION = 2048

        val maxTextureSize: Int by lazy {
            queryMaxTextureSize()
        }

        private fun queryMaxTextureSize(): Int {
            val egl = EGLContext.getEGL() as EGL10
            val display = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
            if (display === EGL10.EGL_NO_DISPLAY) {
                return IMAGE_MAX_BITMAP_DIMENSION
            }

            val version = IntArray(2)
            if (!egl.eglInitialize(display, version)) {
                return IMAGE_MAX_BITMAP_DIMENSION
            }

            try {
                val totalConfigurations = IntArray(1)
                egl.eglGetConfigs(display, null, 0, totalConfigurations)

                val configurationsList = arrayOfNulls<EGLConfig>(totalConfigurations[0])
                egl.eglGetConfigs(display, configurationsList, totalConfigurations[0], totalConfigurations)

                val textureSize = IntArray(1)
                var maximumTextureSize = 0

                for (i in 0 until totalConfigurations[0]) {
                    egl.eglGetConfigAttrib(display, configurationsList[i], EGL10.EGL_MAX_PBUFFER_WIDTH, textureSize)
                    if (maximumTextureSize < textureSize[0]) maximumTextureSize = textureSize[0]
                }

                return max(maximumTextureSize, IMAGE_MAX_BITMAP_DIMENSION)
            } finally {
                egl.eglTerminate(display)
            }
        }
    }

    init {
        throw InstantiationException("This class is not for instantiation")
    }
}
