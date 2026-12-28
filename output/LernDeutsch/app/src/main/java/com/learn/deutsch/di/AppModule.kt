package com.learn.deutsch.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.learn.deutsch.data.ProviderMode
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.database.AppDatabase
import com.learn.deutsch.database.HistoryDao
import com.learn.deutsch.database.MIGRATION_1_2
import com.learn.deutsch.database.MIGRATION_2_3
import com.learn.deutsch.database.VocabDao
import com.learn.deutsch.network.LinguaApi
import com.learn.deutsch.utils.speech.AndroidSpeechInput
import com.learn.deutsch.utils.speech.SpeechInput
import com.learn.deutsch.features.translation.AiTranslationProvider
import com.learn.deutsch.features.translation.MlKitProvider
import com.learn.deutsch.features.translation.MyMemoryProvider
import com.learn.deutsch.features.translation.ProxyTranslationProvider
import com.learn.deutsch.features.translation.TranslationRepository
import com.learn.deutsch.utils.tts.AndroidSpeaker
import com.learn.deutsch.utils.tts.Speaker
import com.learn.deutsch.utils.CommonUrl
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Cache
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/** App-wide singletons. Everything here is created lazily, on first injection. */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    /**
     * One Json configuration for Retrofit and the AI answer parser:
     * - ignoreUnknownKeys / isLenient: APIs and LLMs send extra or slightly malformed fields.
     * - coerceInputValues: a `null` for a non-null field (common in LLM output) becomes its default.
     * - explicitNulls = false: null values are not sent.
     * - encodeDefaults: request DTOs rely on defaults (e.g. response_format) that must be sent.
     */
    @Provides @Singleton
    fun json() = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
        encodeDefaults = true
    }

    @Provides @Singleton
    fun okHttp(@ApplicationContext context: Context): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS) // LLM responses can be slow
        // Thumbnails and covers seen once also show offline: pictures are kept a week on disk.
        // Nothing else is stored (the offline AI model alone is GBs).
        .cache(Cache(File(context.cacheDir, "http"), 50L * 1024 * 1024))
        .addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            val image = response.header("Content-Type")?.startsWith("image/") == true
            response.newBuilder().removeHeader("Pragma")
                .header("Cache-Control", if (image) "public, max-age=604800" else "no-store").build()
        }
        .build()

    @Provides @Singleton
    fun api(client: OkHttpClient, json: Json): LinguaApi = Retrofit.Builder()
        .baseUrl(CommonUrl.MY_MEMORY_BASE)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(LinguaApi::class.java)

    @Provides @Singleton
    fun db(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "lingua.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .build()

    /** A corrupt settings file is replaced with defaults instead of failing every read. */
    @Provides @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }) {
            context.preferencesDataStoreFile("settings")
        }

    @Provides
    fun historyDao(db: AppDatabase): HistoryDao = db.historyDao()

    @Provides
    fun vocabDao(db: AppDatabase): VocabDao = db.vocabDao()

    @Provides @Singleton
    fun translationRepository(
        myMemory: MyMemoryProvider,
        proxy: ProxyTranslationProvider,
        mlKit: MlKitProvider,
        ai: AiTranslationProvider,
        settings: SettingsRepository,
    ) = TranslationRepository(
        mapOf(ProviderMode.MYMEMORY to myMemory, ProviderMode.PROXY to proxy, ProviderMode.OFFLINE to mlKit),
        settings.settings,
        aiFallback = ai,
    )
}

/** Binds the platform speech and TTS implementations; tests use fakes instead. */
@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds abstract fun speechInput(impl: AndroidSpeechInput): SpeechInput
    @Binds abstract fun speaker(impl: AndroidSpeaker): Speaker
}
