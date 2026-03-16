package com.synctube.data.remote.innertube;

import dagger.internal.DaggerGenerated;
import dagger.internal.Factory;
import dagger.internal.QualifierMetadata;
import dagger.internal.ScopeMetadata;
import javax.annotation.processing.Generated;
import javax.inject.Provider;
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
public final class InnertubeService_Factory implements Factory<InnertubeService> {
  private final Provider<OkHttpClient> injectedClientProvider;

  public InnertubeService_Factory(Provider<OkHttpClient> injectedClientProvider) {
    this.injectedClientProvider = injectedClientProvider;
  }

  @Override
  public InnertubeService get() {
    return newInstance(injectedClientProvider.get());
  }

  public static InnertubeService_Factory create(Provider<OkHttpClient> injectedClientProvider) {
    return new InnertubeService_Factory(injectedClientProvider);
  }

  public static InnertubeService newInstance(OkHttpClient injectedClient) {
    return new InnertubeService(injectedClient);
  }
}
