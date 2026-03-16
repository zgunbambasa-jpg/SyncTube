package com.synctube;

import com.synctube.core.network.WebRtcManager;
import dagger.MembersInjector;
import dagger.internal.DaggerGenerated;
import dagger.internal.InjectedFieldSignature;
import dagger.internal.QualifierMetadata;
import javax.annotation.processing.Generated;
import javax.inject.Provider;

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
public final class MainActivity_MembersInjector implements MembersInjector<MainActivity> {
  private final Provider<WebRtcManager> webRtcManagerProvider;

  public MainActivity_MembersInjector(Provider<WebRtcManager> webRtcManagerProvider) {
    this.webRtcManagerProvider = webRtcManagerProvider;
  }

  public static MembersInjector<MainActivity> create(
      Provider<WebRtcManager> webRtcManagerProvider) {
    return new MainActivity_MembersInjector(webRtcManagerProvider);
  }

  @Override
  public void injectMembers(MainActivity instance) {
    injectWebRtcManager(instance, webRtcManagerProvider.get());
  }

  @InjectedFieldSignature("com.synctube.MainActivity.webRtcManager")
  public static void injectWebRtcManager(MainActivity instance, WebRtcManager webRtcManager) {
    instance.webRtcManager = webRtcManager;
  }
}
