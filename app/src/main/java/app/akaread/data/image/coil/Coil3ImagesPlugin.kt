package app.akaread.data.image.coil

import android.content.Context
import android.graphics.drawable.Drawable
import android.text.Spanned
import android.widget.TextView
import coil3.ImageLoader
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.target.Target
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.MarkwonSpansFactory
import io.noties.markwon.image.AsyncDrawable
import io.noties.markwon.image.AsyncDrawableLoader
import io.noties.markwon.image.AsyncDrawableScheduler
import io.noties.markwon.image.DrawableUtils
import io.noties.markwon.image.ImageSpanFactory
import java.util.concurrent.atomic.AtomicBoolean
import coil3.Image as CoilImage
import org.commonmark.node.Image as CommonMarkImage

/** Coil 3 equivalent of Markwon's Coil2-based `CoilImagesPlugin`, which has no Coil 3 release. */
class Coil3ImagesPlugin(
    private val context: Context,
    private val imageLoader: ImageLoader = context.imageLoader,
) : AbstractMarkwonPlugin() {
    private val loader = CoilAsyncDrawableLoader()

    override fun configureSpansFactory(builder: MarkwonSpansFactory.Builder) {
        builder.setFactory(CommonMarkImage::class.java, ImageSpanFactory())
    }

    override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
        builder.asyncDrawableLoader(loader)
    }

    override fun beforeSetText(
        textView: TextView,
        spanned: Spanned,
    ) {
        AsyncDrawableScheduler.unschedule(textView)
    }

    override fun afterSetText(textView: TextView) {
        AsyncDrawableScheduler.schedule(textView)
    }

    private inner class CoilAsyncDrawableLoader : AsyncDrawableLoader() {
        private val cache = HashMap<AsyncDrawable, Disposable>()

        override fun load(drawable: AsyncDrawable) {
            val loaded = AtomicBoolean(false)
            val target = AsyncDrawableTarget(drawable, loaded)
            val request =
                ImageRequest
                    .Builder(context)
                    .data(drawable.destination)
                    .target(target)
                    .build()
            val disposable = imageLoader.enqueue(request)
            if (!loaded.get()) {
                loaded.set(true)
                cache[drawable] = disposable
            }
        }

        override fun cancel(drawable: AsyncDrawable) {
            cache.remove(drawable)?.dispose()
        }

        override fun placeholder(drawable: AsyncDrawable): Drawable? = null

        private inner class AsyncDrawableTarget(
            private val drawable: AsyncDrawable,
            private val loaded: AtomicBoolean,
        ) : Target {
            override fun onSuccess(result: CoilImage) {
                if (cache.remove(drawable) != null || !loaded.get()) {
                    loaded.set(true)
                    if (drawable.isAttached) {
                        val loadedDrawable = result.asDrawable(context.resources)
                        DrawableUtils.applyIntrinsicBoundsIfEmpty(loadedDrawable)
                        drawable.setResult(loadedDrawable)
                    }
                }
            }

            override fun onStart(placeholder: CoilImage?) {
                if (placeholder != null && drawable.isAttached) {
                    val placeholderDrawable = placeholder.asDrawable(context.resources)
                    DrawableUtils.applyIntrinsicBoundsIfEmpty(placeholderDrawable)
                    drawable.setResult(placeholderDrawable)
                }
            }

            override fun onError(error: CoilImage?) {
                if (cache.remove(drawable) != null || !loaded.get()) {
                    loaded.set(true)
                    if (error != null && drawable.isAttached) {
                        val errorDrawable = error.asDrawable(context.resources)
                        DrawableUtils.applyIntrinsicBoundsIfEmpty(errorDrawable)
                        drawable.setResult(errorDrawable)
                    }
                }
            }
        }
    }

    companion object {
        @JvmStatic
        fun create(context: Context): Coil3ImagesPlugin = Coil3ImagesPlugin(context)

        @JvmStatic
        fun create(
            context: Context,
            imageLoader: ImageLoader,
        ): Coil3ImagesPlugin = Coil3ImagesPlugin(context, imageLoader)
    }
}
