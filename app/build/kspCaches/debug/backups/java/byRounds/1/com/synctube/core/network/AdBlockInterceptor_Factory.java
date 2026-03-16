package com.synctube.core.network;

import dagger.internal.DaggerGenerated;
import dagger.internal.Factory;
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
public final class AdBlockInterceptor_Factory implements Factory<AdBlockInterceptor> {
  @Override
  public AdBlockInterceptor get() {
    return newInstance();
  }

  public static AdBlockInterceptor_Factory create() {
    return InstanceHolder.INSTANCE;
  }

  public static AdBlockInterceptor newInstance() {
    return new AdBlockInterceptor();
  }

  private static final class InstanceHolder {
    private static final AdBlockInterceptor_Factory INSTANCE = new AdBlockInterceptor_Factory();
  }
}
