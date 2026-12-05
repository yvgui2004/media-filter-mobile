package com.yvgui.mediafilter

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.yvgui.mediafilter.data.cloud.CloudUploadManager
import com.yvgui.mediafilter.data.hash.HashManager
import com.yvgui.mediafilter.data.process.ProcessingManager
import com.yvgui.mediafilter.data.tag.TaggingManager

class MediaFilterApplication : Application(), ImageLoaderFactory {

    val taggingManager: TaggingManager by lazy { TaggingManager(this) }

    val hashManager: HashManager by lazy { HashManager(this) }

    val processingManager: ProcessingManager by lazy { ProcessingManager(this) }

    val cloudUploadManager: CloudUploadManager by lazy { CloudUploadManager(this) }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            add(VideoFrameDecoder.Factory())
        }
        .build()
}
