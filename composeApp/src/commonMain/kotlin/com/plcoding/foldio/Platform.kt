package com.plcoding.foldio

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform