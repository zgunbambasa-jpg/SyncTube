package com.synctube.core.player;

import android.content.Context;
import com.synctube.data.remote.sponsorblock.SponsorBlockService;
import dagger.internal.DaggerGenerated;
import dagger.internal.Factory;
import dagger.internal.QualifierMetadata;
import dagger.internal.ScopeMetadata;
import javax.annotation.processing.Generated;
import javax.inject.Provider;

@ScopeMetadata("javax.inject.Singleton")
@QualifierMetadata("dagger.hilt.android.qualifiers.ApplicationContext")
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
public final class PlayerController_Factory implements Factory<PlayerController> {
  private final Provider<Context> contextProvider;

  private final Provider<SponsorBlockService> sponsorBlockServiceProvider;

  public PlayerController_Factory(Provider<Context> contextProvider,
      Provider<SponsorBlockService> sponsorBlockServiceProvider) {
    this.contextProvider = contextProvider;
    this.sponsorBlockServiceProvider = sponsorBlockServiceProvider;
  }

  @Override
  public PlayerController get() {
    return newInstance(contextProvider.get(), sponsorBlockServiceProvider.get());
  }

  public static PlayerController_Factory create(Provider<Context> contextProvider,
      Provider<SponsorBlockService> sponsorBlockServiceProvider) {
    return new PlayerController_Factory(contextProvider, sponsorBlockServiceProvider);
  }

  public static PlayerController newInstance(Context context,
      SponsorBlockService sponsorBlockService) {
    return new PlayerController(context, sponsorBlockService);
  }
}
