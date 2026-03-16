package com.synctube.core.di

import android.content.Context
import com.synctube.core.network.AdBlockInterceptor
import com.synctube.core.network.WebRtcManager
import com.synctube.data.remote.innertube.InnertubeService
import com.synctube.data.remote.sponsorblock.SponsorBlockService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

/** OkHttpClient без AdBlockInterceptor — для InnertubeService та ExoPlayer */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class CleanHttpClient

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    @Provides
    @Singleton
    fun provideAdBlockInterceptor(): AdBlockInterceptor = AdBlockInterceptor()

    /** Основний клієнт (з AdBlock) — для WebRTC, SponsorBlock, пошуку */
    @Provides
    @Singleton
    fun provideOkHttpClient(adBlockInterceptor: AdBlockInterceptor): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(adBlockInterceptor)
            .addNetworkInterceptor(
                HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                }
            )
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()

    /** Чистий клієнт БЕЗ AdBlock — для Innertube API та YouTube CDN стрімів */
    @Provides
    @Singleton
    @CleanHttpClient
    fun provideCleanOkHttpClient(): OkHttpClient =
        OkHttpClient.Builder()
            .addNetworkInterceptor(
                HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                }
            )
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

    @Provides
    @Singleton
    fun provideWebRtcManager(
        okHttpClient: OkHttpClient,
        json: Json
    ): WebRtcManager = WebRtcManager(okHttpClient, json)

    /** InnertubeService отримує ЧИСТИЙ клієнт — без AdBlock, щоб YouTube API не блокувався */
    @Provides
    @Singleton
    fun provideInnertubeService(@CleanHttpClient okHttpClient: OkHttpClient): InnertubeService =
        InnertubeService(okHttpClient)

    @Provides
    @Singleton
    fun provideSponsorBlockService(
        okHttpClient: OkHttpClient,
        json: Json
    ): SponsorBlockService = SponsorBlockService(okHttpClient, json)
}
