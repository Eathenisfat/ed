package app.tether;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int BG = 0xFF111111;
    private static final int BAR = 0xFF1C1C1C;
    private static final int BLUE = 0xFF2D6CDF;
    private static final int RED = 0xFFC0392B;

    private SharedPreferences prefs;
    private RelayClient client;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService sender = Executors.newSingleThreadExecutor();

    private ImageView screen;
    private TextView status;
    private Button rightButton;
    private boolean rightNext;
    private int frameW;
    private int frameH;

    private volatile boolean polling;
    private Thread poller;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("tether", MODE_PRIVATE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String url = prefs.getString("relay", "");
        String token = prefs.getString("token", "");
        if (url.isEmpty() || token.isEmpty()) showSetup();
        else showRemote(url, token);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (client != null) startPolling();
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopPolling();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        sender.shutdownNow();
    }

    // ---- Setup screen ----

    private void showSetup() {
        stopPolling();
        client = null;

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setBackgroundColor(BG);
        col.setPadding(dp(28), dp(28), dp(28), dp(28));

        TextView title = new TextView(this);
        title.setText("Tether");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        title.setGravity(Gravity.CENTER);
        col.addView(title);

        TextView hint = new TextView(this);
        hint.setText("Enter your relay address and the password you set on it.");
        hint.setTextColor(0xFFAAAAAA);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(8), 0, dp(20));
        col.addView(hint);

        EditText url = field("https://tether-relay.yourname.workers.dev",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setText(prefs.getString("relay", ""));
        col.addView(url);

        EditText pw = field("Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pw.setText(prefs.getString("token", ""));
        col.addView(pw);

        Button save = button("Connect", BLUE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        col.addView(save, lp);

        save.setOnClickListener(v -> {
            String u = RelayClient.trimSlash(url.getText().toString().trim());
            String t = pw.getText().toString();
            if (!u.startsWith("https://")) {
                toast("The address should start with https://");
                return;
            }
            if (t.isEmpty()) {
                toast("Enter the password");
                return;
            }
            prefs.edit().putString("relay", u).putString("token", t).apply();
            showRemote(u, t);
            startPolling();
        });

        setContentView(col);
    }

    private EditText field(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setSingleLine(true);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0xFF777777);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        e.setLayoutParams(lp);
        return e;
    }

    // ---- Remote screen ----

    private void showRemote(String url, String token) {
        client = new RelayClient(url, token);
        frameW = 0;
        frameH = 0;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        FrameLayout stage = new FrameLayout(this);
        screen = new ImageView(this);
        screen.setScaleType(ImageView.ScaleType.FIT_CENTER);
        stage.addView(screen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        status = new TextView(this);
        status.setText("Connecting...");
        status.setTextColor(Color.WHITE);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        status.setPadding(dp(8), dp(4), dp(8), dp(4));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(0x99000000);
        pill.setCornerRadius(dp(6));
        status.setBackground(pill);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(dp(8), dp(8), 0, 0);
        stage.addView(status, slp);

        root.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(buildBar(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(60)));

        screen.setOnTouchListener(new TouchHandler());
        setContentView(root);
    }

    private View buildBar() {
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setBackgroundColor(BAR);
        scroller.setHorizontalScrollBarEnabled(false);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), 0, dp(6), 0);

        addKey(row, "Enter", "enter");
        addKey(row, "Delete", "backspace");
        addKey(row, "Tab", "tab");
        addKey(row, "Esc", "escape");
        addKey(row, "Copy", "copy");
        addKey(row, "Paste", "paste");
        addKey(row, "Undo", "undo");
        addKey(row, "Alt+Tab", "alttab");

        Button type = button("Type", BLUE);
        type.setOnClickListener(v -> askForText());
        addToRow(row, type);

        rightButton = button("Right", BLUE);
        rightButton.setOnClickListener(v -> {
            rightNext = !rightNext;
            tint(rightButton, rightNext ? RED : BLUE);
        });
        addToRow(row, rightButton);

        Button setup = button("Setup", 0xFF444444);
        setup.setOnClickListener(v -> showSetup());
        addToRow(row, setup);

        scroller.addView(row);
        return scroller;
    }

    private void addKey(LinearLayout row, String label, String key) {
        Button b = button(label, BLUE);
        b.setOnClickListener(v -> send(Commands.key(key)));
        addToRow(row, b);
    }

    private void addToRow(LinearLayout row, Button b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        lp.setMargins(dp(3), 0, dp(3), 0);
        row.addView(b, lp);
    }

    private Button button(String label, int color) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(14), 0, dp(14), 0);
        tint(b, color);
        return b;
    }

    private void tint(Button b, int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(8));
        b.setBackground(bg);
    }

    private void askForText() {
        EditText input = new EditText(this);
        input.setHint("Text to type on the PC");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        new AlertDialog.Builder(this)
                .setTitle("Type")
                .setView(input)
                .setPositiveButton("Send", (d, w) -> {
                    String text = input.getText().toString();
                    if (text.isEmpty()) return;
                    if (text.length() > Commands.MAX_TEXT) {
                        toast("That's too long. Send it in smaller pieces.");
                        return;
                    }
                    send(Commands.text(text));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---- Touch ----

    private final class TouchHandler implements View.OnTouchListener {
        private float downX, downY;
        private boolean moved, handled;
        private final int slop = dp(12);
        private final Runnable longPress = () -> {
            if (!moved && !handled) {
                handled = true;
                clickAt(downX, downY, true);
            }
        };

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    downY = e.getY();
                    moved = false;
                    handled = false;
                    ui.postDelayed(longPress, 500);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(e.getX() - downX) > slop || Math.abs(e.getY() - downY) > slop) {
                        moved = true;
                        ui.removeCallbacks(longPress);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    ui.removeCallbacks(longPress);
                    if (handled) return true;
                    float dx = e.getX() - downX;
                    float dy = e.getY() - downY;
                    if (!moved) {
                        boolean right = rightNext;
                        rightNext = false;
                        tint(rightButton, BLUE);
                        clickAt(downX, downY, right);
                    } else if (Math.abs(dy) > dp(40) && Math.abs(dy) > Math.abs(dx)) {
                        // Swiping down scrolls up, swiping up scrolls down, like a phone.
                        send(Commands.scroll(dy > 0 ? 3 : -3));
                    }
                    v.performClick();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    ui.removeCallbacks(longPress);
                    return true;
                default:
                    return false;
            }
        }
    }

    private void clickAt(float x, float y, boolean right) {
        float[] f = TouchMapper.toFraction(screen.getWidth(), screen.getHeight(), frameW, frameH, x, y);
        if (f == null) return;
        send(Commands.click(f[0], f[1], right));
    }

    // ---- Network ----

    private void send(String json) {
        RelayClient c = client;
        if (c == null) return;
        sender.execute(() -> {
            try {
                int code = c.send(json);
                if (code == 401) ui.post(() -> setStatus("Wrong password. Tap Setup."));
                else if (code != 200) ui.post(() -> setStatus("Relay said " + code));
            } catch (Exception ex) {
                ui.post(() -> setStatus("Couldn't send. Check your connection."));
            }
        });
    }

    private void startPolling() {
        if (polling || client == null) return;
        polling = true;
        final RelayClient c = client;
        poller = new Thread(() -> {
            String haveEtag = null;
            while (polling) {
                long wait = 80;
                try {
                    RelayClient.Frame f = c.fetchFrame(haveEtag);
                    if (f.status == 304) {
                        // Screen hasn't changed; keep the picture we're showing.
                        ui.post(() -> { if (client == c) setStatus("Live"); });
                    } else if (f.status == 200 && f.jpeg != null) {
                        haveEtag = f.etag;
                        Bitmap bmp = BitmapFactory.decodeByteArray(f.jpeg, 0, f.jpeg.length);
                        if (bmp != null) {
                            ui.post(() -> {
                                if (client != c) return;
                                frameW = bmp.getWidth();
                                frameH = bmp.getHeight();
                                screen.setImageBitmap(bmp);
                                setStatus("Live");
                            });
                        }
                    } else if (f.status == 401) {
                        haveEtag = null;
                        ui.post(() -> setStatus("Wrong password. Tap Setup."));
                        wait = 3000;
                    } else if (f.status == 404) {
                        haveEtag = null;
                        ui.post(() -> setStatus("PC is off or not connected"));
                        wait = 1500;
                    } else {
                        final int code = f.status;
                        ui.post(() -> setStatus("Relay said " + code));
                        wait = 2000;
                    }
                } catch (Exception ex) {
                    ui.post(() -> setStatus("No connection"));
                    wait = 2000;
                }
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException ie) {
                    return;
                }
            }
        }, "tether-frames");
        poller.start();
    }

    private void stopPolling() {
        polling = false;
        if (poller != null) {
            poller.interrupt();
            poller = null;
        }
    }

    // ---- Small helpers ----

    private void setStatus(String text) {
        if (status != null) status.setText(text);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
