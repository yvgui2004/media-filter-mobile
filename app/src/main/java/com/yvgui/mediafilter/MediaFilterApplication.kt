package com.yvgui.mediafilter

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.yvgui.mediafilter.data.cloud.CloudUploadManager
import com.yvgui.mediafilter.data.hash.HashManager
import com.yvgui.mediafilter.data.ocr.OcrManager
import com.yvgui.mediafilter.data.process.ProcessingManager
import com.yvgui.mediafilter.data.tag.TaggingManager

class MediaFilterApplication : Application(), ImageLoaderFactory {

    val taggingManager: TaggingManager by lazy { TaggingManager(this) }

    val ocrManager: OcrManager by lazy { OcrManager(this) }

    val hashManager: HashManager by lazy { HashManager(this) }

    val processingManager: ProcessingManager by lazy { ProcessingManager(this) }

    val cloudUploadManager: CloudUploadManager by lazy { CloudUploadManager(this) }

    override fun onCreate() {
        super.onCreate()
        // Construct the OCR coordinator with the process so the first full-library
        // recognition starts in the background without opening the task page.
        ocrManager
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            add(VideoFrameDecoder.Factory())
        }
        .build()
}
