package com.plcoding.foldio.core.data.network

interface ApiKeyProvider {
    fun apiKey(): String
}

class StaticApiKeyProvider(private val apiKey: String) : ApiKeyProvider {
    override fun apiKey(): String = apiKey
}
