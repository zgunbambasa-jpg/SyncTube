package com.synctube.core.di;

import com.synctube.core.network.WebRtcManager;
import dagger.internal.DaggerGenerated;
import dagger.internal.Factory;
import dagger.internal.Preconditions;
import dagger.internal.QualifierMetadata;
import dagger.internal.ScopeMetadata;
import javax.annotation.processing.Generated;
import javax.inject.Provider;
import kotlinx.serialization.json.Json;
import okhttp3.OkHttpClient;

@ScopeMetadata("javax.inject.Singleton")
@QualifierMetadata
@DaggerGenerated
@Generated(
    value = "dagger.internal.codegen.ComponentProcessor",
    comments = "https://dagger.dev"
)
@SuppressWarnings({
    "unchecked",
    "rawtypes",
    "KotlinInternal",
    "KotlinInternalInJava",
    "cast"
})
public final class AppModule_ProvideWebRtcManagerFactory implements Factory<WebRtcManager> {
  private final Provider<OkHttpClient> okHttpClientProvider;

  private final Provider<Json> jsonProvider;

  public AppModule_ProvideWebRtcManagerFactory(Provider<OkHttpClient> okHttpClientProvider,
      Provider<Json> jsonProvider) {
    this.okHttpClientProvider = okHttpClientProvider;
    this.jsonProvider = jsonProvider;
  }

  @Override
  public WebRtcManager get() {
    return provideWebRtcManager(okHttpClientProvider.get(), jsonProvider.get());
  }

  public static AppModule_ProvideWebRtcManagerFactory create(
      Provider<OkHttpClient> okHttpClientProvider, Provider<Json> jsonProvider) {
    return new AppModule_ProvideWebRtcManagerFactory(okHttpClientProvider, jsonProvider);
  }

  public static WebRtcManager provideWebRtcManager(OkHttpClient okHttpClient, Json json) {
    return Preconditions.checkNotNullFromProvides(AppModule.INSTANCE.provideWebRtcManager(okHttpClient, json));
  }
}
