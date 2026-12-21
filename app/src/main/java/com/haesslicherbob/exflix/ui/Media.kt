package com.haesslicherbob.exflix.ui

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import com.haesslicherbob.exflix.data.Api

/** Datenquelle für den Player: HTTP mit dem Schlüssel des Geräts, aber nur für Anfragen an den eigenen Server. */
@UnstableApi
fun Api.mediaSource(connectMs: Int, readMs: Int): DataSource.Factory =
    ResolvingDataSource.Factory(DefaultHttpDataSource.Factory().setConnectTimeoutMs(connectMs).setReadTimeoutMs(readMs)) { spec ->
        val headers = mediaHeaders(spec.uri.toString())
        if (headers.isEmpty()) spec else spec.withAdditionalHeaders(headers)
    }
