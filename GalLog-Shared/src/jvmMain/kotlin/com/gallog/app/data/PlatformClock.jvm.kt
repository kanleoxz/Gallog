package com.gallog.app.data

import java.util.UUID

internal actual fun generatePlatformUuid(): String = UUID.randomUUID().toString()

internal actual fun currentPlatformTimeMillis(): Long = System.currentTimeMillis()
