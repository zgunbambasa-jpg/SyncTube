package com.synctube.core.di;

import com.synctube.core.network.AdBlockInterceptor;
import dagger.internal.DaggerGenerated;
import dagger.internal.Factory;
import dagger.internal.Preconditions;
import dagger.internal.QualifierMetadata;
import dagger.internal.ScopeMetadata;
import javax.annotation.processing.Generated;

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
public final class AppModule_ProvideAdBlockInterceptorFactory implements Factory<AdBlockInterceptor> {
  @Override
  public AdBlockInterceptor get() {
    return provideAdBlockInterceptor();
  }

  public static AppModule_ProvideAdBlockInterceptorFactory create() {
    return InstanceHolder.INSTANCE;
  }

  public static AdBlockInterceptor provideAdBlockInterceptor() {
    return Preconditions.checkNotNullFromProvides(AppModule.INSTANCE.provideAdBlockInterceptor());
  }

  private static final class InstanceHolder {
    private static final AppModule_ProvideAdBlockInterceptorFactory INSTANCE = new AppModule_ProvideAdBlockInterceptorFactory();
  }
}
