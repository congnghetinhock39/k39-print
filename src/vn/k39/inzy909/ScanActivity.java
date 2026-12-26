package vn.k39.inzy909;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.Surface;
import android.view.TextureView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.function.Consumer;

/** Reads one barcode or QR code with the back camera and hands the text to whoever asked. */
public class ScanActivity extends Activity {
    private static final int ASK_CAMERA = 5;
    private static Consumer<String> listener;

    static void start(Activity from, Consumer<String> then) {
        listener = then;
        from.startActivity(new Intent(from, ScanActivity.class));
    }

    private TextureView view;
    private FrameLayout stage;
    private TextView hint;
    private Button lamp;
    private HandlerThread thread;
    private Handler background;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private CaptureRequest.Builder request;
    private ImageReader reader;
    private Surface surface;
    private Size size = new Size(1280, 720);
    private final Decoder decoder = new Decoder();
    private boolean lampOn, done, resumed, opening;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this, 0);
        root.addView(Ui.bar(this, "Quét mã", v -> finish()));
        stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        view = new TextureView(this);
        stage.addView(view, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bottom = Ui.column(this, 12);
        hint = Ui.muted(this, "Đưa mã vạch hoặc mã QR vào khung hình, giữ cách khoảng một gang tay.", 14);
        hint.setGravity(Gravity.CENTER);
        bottom.addView(hint);
        lamp = Ui.button(this, "Bật đèn", false, v -> lamp());
        bottom.addView(lamp);
        root.addView(bottom);
        setContentView(root);
        view.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) {
                open();
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture s) {
            }
        });
        if (state == null && !allowed()) requestPermissions(new String[]{Manifest.permission.CAMERA}, ASK_CAMERA);
    }

    private boolean allowed() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (allowed()) {
            open();
        } else {
            hint.setText("Chưa được dùng máy ảnh. Vào Cài đặt > Ứng dụng > K39 Print > Quyền > Máy ảnh để cho phép.");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        thread = new HandlerThread("scan");
        thread.start();
        background = new Handler(thread.getLooper());
        open();
    }

    @Override
    protected void onPause() {
        resumed = false;
        close();
        thread.quitSafely();
        super.onPause();
    }

    private void open() {
        if (!resumed || opening || camera != null || !allowed() || !view.isAvailable()) return;
        try {
            CameraManager manager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
            String id = null;
            for (String c : manager.getCameraIdList()) {
                Integer facing = manager.getCameraCharacteristics(c).get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraMetadata.LENS_FACING_BACK) {
                    id = c;
                    break;
                }
            }
            if (id == null) {
                hint.setText("Máy này không có máy ảnh sau.");
                return;
            }
            Size best = null;
            for (Size s : manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    .getOutputSizes(ImageFormat.YUV_420_888)) {
                if (best == null || distance(s) < distance(best)) best = s;
            }
            size = best;
            fit();
            opening = true;
            manager.openCamera(id, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice c) {
                    opening = false;
                    if (!resumed) {
                        c.close();
                        return;
                    }
                    camera = c;
                    capture();
                }

                @Override
                public void onDisconnected(CameraDevice c) {
                    opening = false;
                    c.close();
                    camera = null;
                }

                @Override
                public void onError(CameraDevice c, int error) {
                    opening = false;
                    c.close();
                    camera = null;
                    hint.setText("Không mở được máy ảnh. Đóng ứng dụng máy ảnh khác rồi thử lại.");
                }
            }, new Handler(getMainLooper()));
        } catch (Exception e) {
            opening = false;
            hint.setText("Không mở được máy ảnh: " + e.getMessage());
        }
    }

    /** How far a camera size is from the 1280x720 that decodes well and fast. */
    private static long distance(Size s) {
        return Math.abs((long) s.getWidth() - 1280) + Math.abs((long) s.getHeight() - 720);
    }

    /** Keeps the preview's proportions: the sensor is landscape, the screen is upright. */
    private void fit() {
        int w = stage.getWidth(), h = stage.getHeight();
        if (w == 0 || h == 0) return;
        float scale = Math.min(w / (float) size.getHeight(), h / (float) size.getWidth());
        view.setLayoutParams(new FrameLayout.LayoutParams(
                Math.round(size.getHeight() * scale), Math.round(size.getWidth() * scale), Gravity.CENTER));
    }

    private void capture() {
        try {
            SurfaceTexture texture = view.getSurfaceTexture();
            texture.setDefaultBufferSize(size.getWidth(), size.getHeight());
            surface = new Surface(texture);
            reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.YUV_420_888, 2);
            reader.setOnImageAvailableListener(this::frame, background);
            request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(surface);
            request.addTarget(reader.getSurface());
            request.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            camera.createCaptureSession(Arrays.asList(surface, reader.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(CameraCaptureSession s) {
                            if (camera == null) return;
                            session = s;
                            repeat();
                        }

                        @Override
                        public void onConfigureFailed(CameraCaptureSession s) {
                            hint.setText("Không mở được máy ảnh.");
                        }
                    }, new Handler(getMainLooper()));
        } catch (Exception e) {
            hint.setText("Không mở được máy ảnh: " + e.getMessage());
        }
    }

    private void repeat() {
        if (session == null) return;
        try {
            request.set(CaptureRequest.FLASH_MODE,
                    lampOn ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
            session.setRepeatingRequest(request.build(), null, background);
        } catch (Exception e) {
            hint.setText("Máy ảnh bị ngắt: " + e.getMessage());
        }
    }

    private void lamp() {
        lampOn = !lampOn;
        lamp.setText(lampOn ? "Tắt đèn" : "Bật đèn");
        repeat();
    }

    private void frame(ImageReader r) {
        try (Image image = r.acquireLatestImage()) {
            if (image == null || done) return;
            int w = image.getWidth(), h = image.getHeight();
            Image.Plane plane = image.getPlanes()[0];
            ByteBuffer buffer = plane.getBuffer();
            byte[] light = new byte[w * h];
            for (int y = 0; y < h; y++) {
                buffer.position(y * plane.getRowStride());
                buffer.get(light, y * w, w);
            }
            String text = decoder.read(light, w, h);
            if (text != null) {
                done = true;
                runOnUiThread(() -> found(text));
            }
        } catch (IllegalStateException ignored) {
            // the camera closed while a frame was being read
        }
    }

    private void found(String text) {
        if (isFinishing() || isDestroyed()) return;
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        Consumer<String> then = listener;
        listener = null;
        finish();
        if (then != null) then.accept(text);
    }

    private void close() {
        if (session != null) session.close();
        session = null;
        if (camera != null) camera.close();
        camera = null;
        if (reader != null) reader.close();
        reader = null;
        if (surface != null) surface.release();
        surface = null;
        opening = false;
    }
}
