package ai.handmotion.vision;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.util.Collections;

/**
 * Opens the front camera and delivers small analysis frames. The preview the
 * user sees is drawn from these same frames, so there is exactly one camera
 * pipeline and it does not depend on a preview widget from a newer API.
 */
public final class CameraController {
    public interface FrameCallback {
        void onFrame(int[] argb, int width, int height, long timestampNanos);
        void onError(String message);
    }

    final Context context;
    final FrameCallback callback;
    HandlerThread thread;
    Handler handler;
    ImageReader reader;
    CameraDevice device;
    CameraCaptureSession session;
    boolean wantTorch;

    public CameraController(Context context, FrameCallback callback) {
        this.context = context.getApplicationContext();
        this.callback = callback;
    }

    public static boolean hasPermission(Context context) {
        return context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    public void start() {
        if (!hasPermission(context)) {
            callback.onError("Camera permission is not granted.");
            return;
        }
        thread = new HandlerThread("handmotion-camera");
        thread.start();
        handler = new Handler(thread.getLooper());
        handler.post(new Runnable() {
            @Override public void run() { open(); }
        });
    }

    public void stop() {
        if (handler == null) return;
        handler.post(new Runnable() {
            @Override public void run() { close(); }
        });
    }

    public void setTorch(boolean on) {
        wantTorch = on;
    }

    private void open() {
        CameraManager manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        try {
            String id = null;
            for (String candidate : manager.getCameraIdList()) {
                Integer facing = manager.getCameraCharacteristics(candidate)
                        .get(android.hardware.camera2.CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT) {
                    id = candidate;
                    break;
                }
            }
            if (id == null) {
                String[] ids = manager.getCameraIdList();
                if (ids.length == 0) {
                    callback.onError("This device has no camera.");
                    return;
                }
                id = ids[0];
            }
            reader = ImageReader.newInstance(320, 240, ImageFormat.YUV_420_888, 2);
            reader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
                @Override public void onImageAvailable(ImageReader reader) {
                    Image image = reader.acquireLatestImage();
                    if (image == null) return;
                    try {
                        int[] argb = yuvToArgb(image);
                        callback.onFrame(argb, image.getWidth(), image.getHeight(), image.getTimestamp());
                    } catch (RuntimeException ex) {
                        callback.onError("Could not read a camera frame.");
                    } finally {
                        image.close();
                    }
                }
            }, handler);
            manager.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice camera) {
                    device = camera;
                    createSession();
                }
                @Override public void onDisconnected(CameraDevice camera) {
                    camera.close();
                    device = null;
                }
                @Override public void onError(CameraDevice camera, int error) {
                    camera.close();
                    device = null;
                    callback.onError("Camera error " + error);
                }
            }, handler);
        } catch (CameraAccessException | SecurityException ex) {
            callback.onError("Could not open the camera.");
        }
    }

    private void createSession() {
        try {
            Surface surface = reader.getSurface();
            device.createCaptureSession(Collections.singletonList(surface), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession s) {
                    session = s;
                    try {
                        CaptureRequest.Builder b = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        b.addTarget(reader.getSurface());
                        b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                        if (wantTorch) b.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH);
                        s.setRepeatingRequest(b.build(), null, handler);
                    } catch (CameraAccessException ex) {
                        callback.onError("Could not start the camera preview.");
                    }
                }
                @Override public void onConfigureFailed(CameraCaptureSession s) {
                    callback.onError("Camera configuration failed.");
                }
            }, handler);
        } catch (CameraAccessException ex) {
            callback.onError("Could not configure the camera.");
        }
    }

    private void close() {
        if (session != null) { session.close(); session = null; }
        if (device != null) { device.close(); device = null; }
        if (reader != null) { reader.close(); reader = null; }
        if (thread != null) { thread.quitSafely(); thread = null; }
    }

    static int[] yuvToArgb(Image image) {
        int width = image.getWidth();
        int height = image.getHeight();
        Image.Plane yPlane = image.getPlanes()[0];
        Image.Plane uPlane = image.getPlanes()[1];
        Image.Plane vPlane = image.getPlanes()[2];
        ByteBuffer yBuf = yPlane.getBuffer();
        ByteBuffer uBuf = uPlane.getBuffer();
        ByteBuffer vBuf = vPlane.getBuffer();
        int yRow = yPlane.getRowStride();
        int uvRow = uPlane.getRowStride();
        int uvPixel = uPlane.getPixelStride();
        int[] out = new int[width * height];
        for (int row = 0; row < height; row++) {
            for (int col = 0; col < width; col++) {
                int y = yBuf.get(row * yRow + col) & 0xff;
                int uvIndex = (row / 2) * uvRow + (col / 2) * uvPixel;
                int u = (uBuf.get(Math.min(uvIndex, uBuf.limit() - 1)) & 0xff) - 128;
                int v = (vBuf.get(Math.min(uvIndex, vBuf.limit() - 1)) & 0xff) - 128;
                int r = clamp(y + ((1436 * v) >> 10));
                int g = clamp(y - ((354 * u + 732 * v) >> 10));
                int b = clamp(y + ((1814 * u) >> 10));
                out[row * width + col] = 0xff000000 | (r << 16) | (g << 8) | b;
            }
        }
        return out;
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    public Size analysisSize() {
        return new Size(320, 240);
    }
}
