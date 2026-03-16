package com.synctube.core.di;

import com.synctube.core.network.AdBlockInterceptor;
import dagger.internal.DaggerGenerated;
import dagger.internal.Factory;
import dagger.internal.Preconditions;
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
public final class AppModule_ProvideOkHttpClientFactory implements Factory<OkHttpClient> {
  private final Provider<AdBlockInterceptor> adBlockInterceptorProvider;

  public AppModule_ProvideOkHttpClientFactory(
      Provider<AdBlockInterceptor> adBlockInterceptorProvider) {
    this.adBlockInterceptorProvider = adBlockInterceptorProvider;
  }

  @Override
  public OkHttpClient get() {
    return provideOkHttpClient(adBlockInterceptorProvider.get());
  }

  public static AppModule_ProvideOkHttpClientFactory create(
      Provider<AdBlockInterceptor> adBlockInterceptorProvider) {
    return new AppModule_ProvideOkHttpClientFactory(adBlockInterceptorProvider);
  }

  public static OkHttpClient provideOkHttpClient(AdBlockInterceptor adBlockInterceptor) {
    return Preconditions.checkNotNullFromProvides(AppModule.INSTANCE.provideOkHttpClient(adBlockInterceptor));
  }
}
