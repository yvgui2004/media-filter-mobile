package com.yvgui.mediafilter.data.process

/** Engine failure with a stable code and user-facing Chinese message. */
class ProcessException(
    val code: String,
    override val message: String,
) : Exception(message)
