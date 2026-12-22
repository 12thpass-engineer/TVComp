package com.freerdp.freerdpcore.services;
import android.content.Context;
import android.graphics.Bitmap;
/** Thin application bridge to upstream FreeRDP Android JNI. */
public class LibFreeRDP {
 public interface Listener {
 boolean authenticate(long id,StringBuilder username,StringBuilder domain,StringBuilder password);
 void state(long id,String state); void resize(long id,int width,int height); void update(long id,int x,int y,int width,int height);
 int certificate(long id,String host,long port,String subject,String issuer,String fingerprint,boolean changed);
 }
 public static volatile Listener listener;
 public static synchronized void load() { System.loadLibrary("freerdp-android"); System.loadLibrary("winpr3"); System.loadLibrary("freerdp3"); System.loadLibrary("freerdp-client3"); }
 public LibFreeRDP() {}
public static native boolean freerdp_has_h264();
public static native boolean freerdp_has_camera_redirection();
public static native String freerdp_get_jni_version();
public static native String freerdp_get_version();
public static native String freerdp_get_build_revision();
public static native String freerdp_get_build_config();
public static native long freerdp_new(Context context);
public static native void freerdp_free(long inst);
public static native boolean freerdp_parse_arguments(long inst, String[] args);
public static native boolean freerdp_connect(long inst);
public static native boolean freerdp_disconnect(long inst);
public static native void freerdp_set_foreground(long inst, boolean foreground);
public static native boolean freerdp_update_graphics(long inst, Bitmap bitmap, int x, int y,
	                                                      int width, int height);
public static native boolean freerdp_send_cursor_event(long inst, int x, int y, int flags);
public static native boolean freerdp_send_key_event(long inst, int keycode, boolean down);
public static native boolean freerdp_send_unicodekey_event(long inst, int keycode,
	                                                            boolean down);
public static native boolean freerdp_send_key_as_unicode_event(long inst, int keycode,
	                                                                String text, int modmask,
	                                                                boolean down);
public static native boolean freerdp_is_unicode_input_supported(long inst);
public static native boolean freerdp_send_clipboard_data(long inst, String data);
public static native boolean freerdp_send_clipboard_image_data(long inst, byte[] data,
	                                                                String mimeType);
public static native boolean freerdp_send_monitor_layout(long inst, int width, int height);
public static native String freerdp_get_last_error_string(long inst);
public static void OnConnectionSuccess(long inst) { if(listener!=null) listener.state(inst,"ConnectionSuccess"); }
public static void OnConnectionFailure(long inst) { if(listener!=null) listener.state(inst,"ConnectionFailure"); }
public static void OnPreConnect(long inst) { if(listener!=null) listener.state(inst,"PreConnect"); }
public static void OnDisconnecting(long inst) { if(listener!=null) listener.state(inst,"Disconnecting"); }
public static void OnDisconnected(long inst) { if(listener!=null) listener.state(inst,"Disconnected"); }
public static void OnSettingsChanged(long inst, int width, int height, int bpp) { if(listener!=null) listener.resize(inst,width,height); }
public static boolean OnAuthenticate(long inst, StringBuilder username, StringBuilder domain,
	                                      StringBuilder password) { return listener!=null && listener.authenticate(inst,username,domain,password); }
public static boolean OnGatewayAuthenticate(long inst, StringBuilder username,
	                                             StringBuilder domain, StringBuilder password) { return false; }
public static int OnVerifyCertificateEx(long inst, String host, long port, String commonName,
	                                       String subject, String issuer, String fingerprint,
	                                       long flags) { return listener==null ? 0 : listener.certificate(inst,host,port,subject,issuer,fingerprint,false); }
public static int OnVerifyChangedCertificateEx(long inst, String host, long port,
	                                                String commonName, String subject,
	                                                String issuer, String fingerprint,
	                                                String oldSubject, String oldIssuer,
	                                                String oldFingerprint, long flags) { return listener==null ? 0 : listener.certificate(inst,host,port,subject,issuer,fingerprint,true); }
public static boolean OnExperimentalFeature(long inst, int feature) { return false; }
public static void OnGraphicsUpdate(long inst, int x, int y, int width, int height) { if(listener!=null) listener.update(inst,x,y,width,height); }
public static void OnGraphicsResize(long inst, int width, int height, int bpp) { if(listener!=null) listener.resize(inst,width,height); }
public static void OnRemoteClipboardChanged(long inst, String data) {  }
public static void OnRemoteClipboardImageChanged(long inst, byte[] data) {  }
public static void OnPointerSet(long inst, int[] pixels, int width, int height, int hotX,
	                                 int hotY) {  }
public static void OnPointerSetNull(long inst) {  }
public static void OnReconnecting(long inst) { if(listener!=null) listener.state(inst,"Reconnecting"); }
public static void OnPointerSetDefault(long inst) {  }
public static void OnRailWindowUpdate(long inst, long windowId, int width, int height,
	                                       int[] pixels) {  }
public static void OnRailWindowMove(long inst, long windowId, int x, int y, int w, int h) {  }
public static void OnRailWindowHide(long inst, long windowId) {  }
public static void OnRailWindowDestroy(long inst, long windowId) {  }
public static void OnRailSessionEnd(long inst) {  }
public static void OnRailMonitoredDesktop(long inst, long[] windowIds, long activeWindowId) {  }
}