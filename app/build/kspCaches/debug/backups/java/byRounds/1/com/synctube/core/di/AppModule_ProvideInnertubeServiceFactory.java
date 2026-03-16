package com.synctube.core.di;

import com.synctube.data.remote.innertube.InnertubeService;
import dagger.internal.DaggerGenerated;
import dagger.internal.Factory;
import dagger.internal.Preconditions;
import dagger.internal.QualifierMetadata;
import dagger.internal.ScopeMetadata;
import javax.annotation.processing.Generated;
import javax.inject.Provider;
import okhttp3.OkHttpClient;

@ScopeMetadata("javax.inject.Singleton")
@QualifierMetadata("com.synctube.core.di.CleanHttpClient")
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
public final class AppModule_ProvideInnertubeServiceFactory implements Factory<InnertubeService> {
  private final Provider<OkHttpClient> okHttpClientProvider;

  public AppModule_ProvideInnertubeServiceFactory(Provider<OkHttpClient> okHttpClientProvider) {
    this.okHttpClientProvider = okHttpClientProvider;
  }

  @Override
  public InnertubeService get() {
    return provideInnertubeService(okHttpClientProvider.get());
  }

  public static AppModule_ProvideInnertubeServiceFactory create(
      Provider<OkHttpClient> okHttpClientProvider) {
    return new AppModule_ProvideInnertubeServiceFactory(okHttpClientProvider);
  }

  public static InnertubeService provideInnertubeService(OkHttpClient okHttpClient) {
    return Preconditions.checkNotNullFromProvides(AppModule.INSTANCE.provideInnertubeService(okHttpClient));
  }
}
