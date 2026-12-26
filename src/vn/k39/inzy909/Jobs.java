package vn.k39.inzy909;

import android.app.Activity;
import android.app.AlertDialog;

import java.util.concurrent.atomic.AtomicBoolean;

/** The "printing" box shared by the screens: shows progress, the wait for a busy printer, and lets it be cancelled. */
final class Jobs implements Printer.Waiting {
    private final Activity activity;
    private final AtomicBoolean cancel = new AtomicBoolean();
    private final AlertDialog box;

    Jobs(Activity a) {
        activity = a;
        box = new AlertDialog.Builder(a)
                .setTitle("Đang in...")
                .setMessage("Đang gửi sang máy in.")
                .setCancelable(false)
                .setNegativeButton("Hủy", null)
                .show();
        // Pressing Cancel must not close the box: the printing thread closes it once it has really stopped.
        box.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
            cancel.set(true);
            box.setMessage("Đang hủy...");
        });
    }

    void say(String message) {
        activity.runOnUiThread(() -> {
            if (!cancel.get()) box.setMessage(message);
        });
    }

    @Override public void waiting(int seconds) {
        say("Máy in đang bận hoặc chưa bật.\nĐang chờ tới lượt... " + seconds + " giây");
    }

    @Override public boolean cancelled() {
        return cancel.get();
    }

    void close() {
        if (!activity.isDestroyed()) box.dismiss();
    }
}
