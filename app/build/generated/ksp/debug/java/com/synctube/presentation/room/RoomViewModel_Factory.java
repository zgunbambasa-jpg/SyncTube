package com.synctube.presentation.room;

import androidx.lifecycle.SavedStateHandle;
import com.synctube.core.network.WebRtcManager;
import com.synctube.core.player.PlayerController;
import com.synctube.data.remote.innertube.InnertubeService;
import dagger.internal.DaggerGenerated;
import dagger.internal.Factory;
import dagger.internal.QualifierMetadata;
import dagger.internal.ScopeMetadata;
import javax.annotation.processing.Generated;
import javax.inject.Provider;

@ScopeMetadata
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
public final class RoomViewModel_Factory implements Factory<RoomViewModel> {
  private final Provider<SavedStateHandle> savedStateHandleProvider;

  private final Provider<WebRtcManager> webRtcManagerProvider;

  private final Provider<PlayerController> playerControllerProvider;

  private final Provider<InnertubeService> innertubeServiceProvider;

  public RoomViewModel_Factory(Provider<SavedStateHandle> savedStateHandleProvider,
      Provider<WebRtcManager> webRtcManagerProvider,
      Provider<PlayerController> playerControllerProvider,
      Provider<InnertubeService> innertubeServiceProvider) {
    this.savedStateHandleProvider = savedStateHandleProvider;
    this.webRtcManagerProvider = webRtcManagerProvider;
    this.playerControllerProvider = playerControllerProvider;
    this.innertubeServiceProvider = innertubeServiceProvider;
  }

  @Override
  public RoomViewModel get() {
    return newInstance(savedStateHandleProvider.get(), webRtcManagerProvider.get(), playerControllerProvider.get(), innertubeServiceProvider.get());
  }

  public static RoomViewModel_Factory create(Provider<SavedStateHandle> savedStateHandleProvider,
      Provider<WebRtcManager> webRtcManagerProvider,
      Provider<PlayerController> playerControllerProvider,
      Provider<InnertubeService> innertubeServiceProvider) {
    return new RoomViewModel_Factory(savedStateHandleProvider, webRtcManagerProvider, playerControllerProvider, innertubeServiceProvider);
  }

  public static RoomViewModel newInstance(SavedStateHandle savedStateHandle,
      WebRtcManager webRtcManager, PlayerController playerController,
      InnertubeService innertubeService) {
    return new RoomViewModel(savedStateHandle, webRtcManager, playerController, innertubeService);
  }
}
