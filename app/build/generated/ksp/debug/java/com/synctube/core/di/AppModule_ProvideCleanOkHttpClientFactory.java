package com.synctube.core.di;

import dagger.internal.DaggerGenerated;
import dagger.internal.Factory;
import dagger.internal.Preconditions;
import dagger.internal.QualifierMetadata;
import dagger.internal.ScopeMetadata;
import javax.annotation.processing.Generated;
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
public final class AppModule_ProvideCleanOkHttpClientFactory implements Factory<OkHttpClient> {
  @Override
  public OkHttpClient get() {
    return provideCleanOkHttpClient();
  }

  public static AppModule_ProvideCleanOkHttpClientFactory create() {
    return InstanceHolder.INSTANCE;
  }

  public static OkHttpClient provideCleanOkHttpClient() {
    return Preconditions.checkNotNullFromProvides(AppModule.INSTANCE.provideCleanOkHttpClient());
  }

  private static final class InstanceHolder {
    private static final AppModule_ProvideCleanOkHttpClientFactory INSTANCE = new AppModule_ProvideCleanOkHttpClientFactory();
  }
}
