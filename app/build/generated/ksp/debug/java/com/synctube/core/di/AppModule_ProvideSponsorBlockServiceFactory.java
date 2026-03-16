package com.synctube.core.di;

import com.synctube.data.remote.sponsorblock.SponsorBlockService;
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
public final class AppModule_ProvideSponsorBlockServiceFactory implements Factory<SponsorBlockService> {
  private final Provider<OkHttpClient> okHttpClientProvider;

  private final Provider<Json> jsonProvider;

  public AppModule_ProvideSponsorBlockServiceFactory(Provider<OkHttpClient> okHttpClientProvider,
      Provider<Json> jsonProvider) {
    this.okHttpClientProvider = okHttpClientProvider;
    this.jsonProvider = jsonProvider;
  }

  @Override
  public SponsorBlockService get() {
    return provideSponsorBlockService(okHttpClientProvider.get(), jsonProvider.get());
  }

  public static AppModule_ProvideSponsorBlockServiceFactory create(
      Provider<OkHttpClient> okHttpClientProvider, Provider<Json> jsonProvider) {
    return new AppModule_ProvideSponsorBlockServiceFactory(okHttpClientProvider, jsonProvider);
  }

  public static SponsorBlockService provideSponsorBlockService(OkHttpClient okHttpClient,
      Json json) {
    return Preconditions.checkNotNullFromProvides(AppModule.INSTANCE.provideSponsorBlockService(okHttpClient, json));
  }
}
