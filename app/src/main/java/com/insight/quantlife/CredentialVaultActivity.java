package com.insight.quantlife;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

import javax.crypto.Cipher;

public final class CredentialVaultActivity extends Activity {
    static final String OPEN_LABEL = "credentialOpenLabel";
    static final String OPEN_ID = "credentialOpenId";
    static final String AUTO_REVEAL = "credentialAutoReveal";
    private static final int ACCENT = Color.rgb(32, 89, 58);
    private static final int INK = Color.rgb(22, 39, 32);
    private static final int MUTED = Color.rgb(77, 94, 85);
    private static final int BACKGROUND = Color.rgb(245, 248, 245);
    private static final long REVEAL_MS = 20_000;
    private static final long AUTH_TIMEOUT_MS = 60_000;

    private enum Page { LIST, EDIT, REVEAL }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean directReveal;
    private String initialOpenLabel;
    private String initialOpenId;
    private CredentialVault.Entry pendingOpenEntry;
    private final Runnable hideReveal = () -> {
        if (directReveal) finish();
        else showList();
    };
    private CredentialVault vault;
    private LinearLayout body;
    private Page page = Page.LIST;
    private String query = "";
    private EditText accountInput;
    private EditText passwordInput;
    private TextView accountValue;
    private TextView passwordValue;
    private char[] visibleAccount;
    private char[] visiblePassword;
    private boolean needsDeviceLock;
    private PendingAuth pendingAuth;
    private boolean resumed;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            int light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            View decor = getWindow().getDecorView();
            decor.post(() -> {
                android.view.WindowInsetsController bars = decor.getWindowInsetsController();
                if (bars != null) bars.setSystemBarsAppearance(light, light);
            });
        }
        if (Build.VERSION.SDK_INT >= 31) getWindow().setHideOverlayWindows(true);

        vault = new CredentialVault(this);
        String initialLabel = getIntent().getStringExtra(OPEN_LABEL);
        initialOpenId = getIntent().getStringExtra(OPEN_ID);
        directReveal = getIntent().getBooleanExtra(AUTO_REVEAL, false);
        if (initialLabel != null && initialLabel.length() <= CredentialVault.LABEL_LIMIT) initialOpenLabel = initialLabel.trim();
        showList();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (needsDeviceLock && getSystemService(KeyguardManager.class).isDeviceSecure()) showList();
        completeAuthentication();
        openPendingEntry();
    }

    @Override protected void onPause() {
        resumed = false;
        if (page != Page.LIST) showList();
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) {
            completeAuthentication();
            openPendingEntry();
        }
        else if (page == Page.REVEAL) showList();
    }

    @Override protected void onDestroy() {
        endAuthentication();
        clearSensitiveViews();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (pendingAuth != null) endAuthentication();
        else if (page != Page.LIST) showList();
        else super.onBackPressed();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int obscured = MotionEvent.FLAG_WINDOW_IS_OBSCURED;
        if (Build.VERSION.SDK_INT >= 29) obscured |= MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED;
        if ((event.getFlags() & obscured) != 0) return false;
        return super.dispatchTouchEvent(event);
    }

    private void showList() {
        screen("账号库", Page.LIST);
        if (Build.VERSION.SDK_INT < 30) {
            hint("账号库需要 Android 11 或更新版本，以支持由系统验证解锁。");
            return;
        }
        needsDeviceLock = !getSystemService(KeyguardManager.class).isDeviceSecure();
        if (needsDeviceLock) {
            hint("请先在手机设置中设定锁屏 PIN、图案或密码。");
            button(body, "打开系统安全设置", false, () -> startActivity(
                    new android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)));
            return;
        }
        final List<CredentialVault.Entry> entries;
        try {
            entries = vault.list();
        } catch (RuntimeException error) {
            hint("无法读取账号库。请返回后重新打开。");
            return;
        }
        button(body, "新增账号", true, () -> showEditor(null, null));
        if (entries.isEmpty()) {
            heading("还没有账号");
            hint("手动添加平台名称、账号和密码。账号库仅保存在此设备上，换机或卸载前请保留其他安全副本。");
            if (initialOpenId != null || initialOpenLabel != null) {
                notifyUser("账号库中没有找到指定账号");
                initialOpenId = null;
                initialOpenLabel = null;
                directReveal = false;
            }
            return;
        }

        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        body.addView(rows);
        renderRows(rows, entries);
        if (initialOpenId != null || initialOpenLabel != null) {
            String requestedId = initialOpenId;
            String requested = initialOpenLabel;
            initialOpenId = null;
            initialOpenLabel = null;
            CredentialVault.Entry match = null;
            for (CredentialVault.Entry entry : entries) {
                if (requestedId != null && entry.id.equals(requestedId)) {
                    match = entry;
                    break;
                }
                if (requestedId == null && entry.label.equalsIgnoreCase(requested)) {
                    match = entry;
                    break;
                }
            }
            if (match == null && requestedId == null) {
                String normalized = requested.toLowerCase(Locale.ROOT);
                for (CredentialVault.Entry entry : entries) {
                    String label = entry.label.toLowerCase(Locale.ROOT);
                    if (label.startsWith(normalized + " ") || label.startsWith(normalized + "·") || label.startsWith(normalized + " ·")) {
                        if (match != null) {
                            match = null;
                            break;
                        }
                        match = entry;
                    }
                }
            }
            if (match == null) {
                directReveal = false;
                notifyUser("账号库中没有找到指定账号，请从账号库手动选择");
            } else {
                pendingOpenEntry = match;
                handler.post(this::openPendingEntry);
            }
        }
    }

    private void openPendingEntry() {
        if (pendingOpenEntry == null || !resumed || !hasWindowFocus() || isFinishing() || isDestroyed()) return;
        CredentialVault.Entry selected = pendingOpenEntry;
        pendingOpenEntry = null;
        authenticateRead(selected, false);
    }

    private void renderRows(LinearLayout rows, List<CredentialVault.Entry> entries) {
        rows.removeAllViews();
        for (CredentialVault.Entry entry : entries) {
            Button item = button(rows, entry.label, false, () -> accountOptions(entry));
            item.setAllCaps(false);
            item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        }
        if (rows.getChildCount() == 0) label(rows, "还没有账号");
    }

    private void accountOptions(CredentialVault.Entry entry) {
        if (pendingAuth != null) return;
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(entry.label)
                .setItems(new String[]{"查看账号和密码", "编辑账号", "删除账号"}, (d, which) -> {
                    if (which == 2) confirmDeletion(entry);
                    else authenticateRead(entry, which == 1);
                }).setNegativeButton("取消", null).create();
        showSecureDialog(dialog);
    }

    private void confirmDeletion(CredentialVault.Entry entry) {
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("删除账号")
                .setMessage("删除后无法从知时的备份恢复。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, which) -> {
                    try {
                        CredentialVault.EncryptedEntry stored = vault.read(entry);
                        authenticate("验证身份以删除账号", vault.prepareDecryption(stored), null, cipher -> {
                            vault.delete(stored, cipher);
                            showList();
                            notifyUser("账号已删除");
                        });
                    } catch (Exception error) {
                        notifyUser("无法删除账号。请检查设备锁屏设置后重试。");
                    }
                }).create();
        showSecureDialog(dialog);
    }

    private void authenticateRead(CredentialVault.Entry entry, boolean edit) {
        try {
            CredentialVault.EncryptedEntry stored = vault.read(entry);
            authenticate(edit ? "验证身份以编辑账号" : "验证身份以查看账号",
                    vault.prepareDecryption(stored), null, cipher -> {
                        try (CredentialVault.Fields fields = vault.decrypt(stored, cipher)) {
                            if (edit) showEditor(stored, fields);
                            else showReveal(entry, fields);
                        }
                    });
        } catch (Exception error) {
            notifyUser("无法解锁账号。请检查设备锁屏设置后重试。");
        }
    }

    private void showEditor(CredentialVault.EncryptedEntry existing, CredentialVault.Fields fields) {
        screen(existing == null ? "新增账号" : "编辑账号", Page.EDIT);
        EditText name = labeledInput("平台或别名", "例如 QQ · 个人", false, CredentialVault.LABEL_LIMIT);
        hint("列表显示这个名称。账号、密码和验证码请勿填在这里。");
        accountInput = labeledInput("登录账号", "", true, CredentialVault.ACCOUNT_LIMIT);
        passwordInput = labeledInput("密码", "", true, CredentialVault.PASSWORD_LIMIT);
        if (existing != null && fields != null) {
            name.setText(existing.entry.label);
            accountInput.setText(java.nio.CharBuffer.wrap(fields.account), TextView.BufferType.EDITABLE);
            passwordInput.setText(java.nio.CharBuffer.wrap(fields.password), TextView.BufferType.EDITABLE);
        }
        button(body, "保存", true, () -> saveEditor(existing, name));
    }

    private void saveEditor(CredentialVault.EncryptedEntry existing, EditText name) {
        if (pendingAuth != null || page != Page.EDIT) return;
        String label = name.getText().toString().trim();
        if (label.isEmpty()) { name.setError("请填写平台或别名"); return; }
        if (TextUtils.getTrimmedLength(accountInput.getText()) == 0) {
            accountInput.setError("请填写登录账号");
            return;
        }
        if (passwordInput.length() == 0) { passwordInput.setError("请填写密码"); return; }
        boolean adding = existing == null;
        CredentialVault.Entry entry = adding ? CredentialVault.Entry.create(label)
                : new CredentialVault.Entry(existing.entry.id, label);
        Cipher cipher;
        try {
            cipher = vault.prepareEncryption(adding);
        } catch (Exception error) {
            notifyUser("无法保存账号。请检查设备锁屏设置后重试。");
            return;
        }
        CredentialVault.Fields fields = new CredentialVault.Fields(copy(accountInput), copy(passwordInput));
        authenticate("验证身份以保存账号", cipher, fields, authorized -> {
            vault.save(entry, fields, authorized, existing);
            query = "";
            showList();
            notifyUser("账号已保存");
        });
    }

    private void showReveal(CredentialVault.Entry entry, CredentialVault.Fields fields) {
        screen(entry.label, Page.REVEAL);
        visibleAccount = fields.account.clone();
        visiblePassword = fields.password.clone();
        accountValue = secret("登录账号", visibleAccount);
        passwordValue = secret("密码", visiblePassword);
        button(body, "隐藏", true, () -> showList());
        hint("20 秒后自动隐藏。再次查看需重新验证身份。");
        handler.postDelayed(hideReveal, REVEAL_MS);
    }

    private TextView secret(String title, char[] value) {
        label(body, title);
        TextView view = new TextView(this) {
            @Override public void onInitializeAccessibilityNodeInfo(
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setText(null);
            }

            @Override public void sendAccessibilityEventUnchecked(
                    android.view.accessibility.AccessibilityEvent event) {
                // Credentials are shown visually and are not part of the accessibility transcript.
            }
        };
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        view.setTextColor(INK);
        view.setTextSize(20);
        view.setTypeface(Typeface.MONOSPACE);
        view.setText(value, 0, value.length);
        view.setTextIsSelectable(false);
        body.addView(view, new LinearLayout.LayoutParams(-1, -2));
        return view;
    }

    private void clearSensitiveViews() {
        handler.removeCallbacks(hideReveal);
        if (accountValue != null) accountValue.setText("");
        if (passwordValue != null) passwordValue.setText("");
        if (accountInput != null) accountInput.getText().clear();
        if (passwordInput != null) passwordInput.getText().clear();
        if (visibleAccount != null) java.util.Arrays.fill(visibleAccount, (char) 0);
        if (visiblePassword != null) java.util.Arrays.fill(visiblePassword, (char) 0);
        visibleAccount = visiblePassword = null;
        accountValue = passwordValue = null;
        accountInput = passwordInput = null;
    }

    private interface AuthenticatedOperation { void run(Cipher cipher) throws Exception; }

    private final class PendingAuth {
        final CancellationSignal cancellation = new CancellationSignal();
        final CredentialVault.Fields fields;
        final AuthenticatedOperation operation;
        final long expiresAt = SystemClock.elapsedRealtime() + AUTH_TIMEOUT_MS;
        final Runnable timeout = () -> {
            if (this == pendingAuth) {
                endAuthentication();
                notifyUser("验证已超时，请重试");
            }
        };
        Cipher authorized;

        PendingAuth(CredentialVault.Fields fields, AuthenticatedOperation operation) {
            this.fields = fields;
            this.operation = operation;
        }

        void clear() {
            handler.removeCallbacks(timeout);
            cancellation.cancel();
            if (fields != null) fields.close();
            authorized = null;
        }
    }

    private void authenticate(String title, Cipher cipher, CredentialVault.Fields fields,
                              AuthenticatedOperation operation) {
        if (pendingAuth != null || !resumed) {
            if (fields != null) fields.close();
            return;
        }
        int authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG
                | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
        PendingAuth request = new PendingAuth(fields, operation);
        pendingAuth = request;
        try {
            BiometricPrompt prompt = new BiometricPrompt.Builder(this).setTitle(title)
                    .setSubtitle("使用设备 PIN 或已录入的指纹、人脸")
                    .setAllowedAuthenticators(authenticators).setConfirmationRequired(true).build();
            handler.postDelayed(request.timeout, AUTH_TIMEOUT_MS);
            prompt.authenticate(new BiometricPrompt.CryptoObject(cipher), request.cancellation, getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    if (pendingAuth != request) return;
                    BiometricPrompt.CryptoObject cryptoObject = result.getCryptoObject();
                    request.authorized = cryptoObject == null ? null : cryptoObject.getCipher();
                    if (request.authorized == null) {
                        endAuthentication();
                        notifyUser("系统未能解锁账号库，请重试");
                        return;
                    }
                    completeAuthentication();
                }

                @Override public void onAuthenticationError(int code, CharSequence error) {
                    if (pendingAuth != request) return;
                    endAuthentication();
                    if (code != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                            && code != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED) {
                        notifyUser("验证未完成，请重试或使用锁屏 PIN");
                    }
                }
            });
        } catch (RuntimeException error) {
            endAuthentication();
            notifyUser("没有可用的系统验证方式。请检查手机的锁屏和生物识别设置。");
        }
    }

    private void completeAuthentication() {
        PendingAuth request = pendingAuth;
        if (request == null || request.authorized == null || !resumed || !hasWindowFocus()) return;
        pendingAuth = null;
        try {
            if (SystemClock.elapsedRealtime() >= request.expiresAt) {
                notifyUser("验证已超时，请重试");
                return;
            }
            request.operation.run(request.authorized);
        } catch (Exception error) {
            notifyUser("账号库操作未完成，请重试");
        } finally {
            request.clear();
        }
    }

    private void endAuthentication() {
        PendingAuth request = pendingAuth;
        pendingAuth = null;
        if (request != null) request.clear();
    }

    private void screen(String title, Page next) {
        if (passwordInput != null) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(passwordInput.getWindowToken(), 0);
        }
        clearSensitiveViews();
        page = next;
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACKGROUND);
        scroll.setSaveFromParentEnabled(false);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setFocusableInTouchMode(true);
        body.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        if (Build.VERSION.SDK_INT >= 29) {
            body.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        }
        scroll.addView(body);
        int gutter = dp(20);
        body.setPadding(gutter, gutter, gutter, gutter);
        if (Build.VERSION.SDK_INT >= 30) {
            scroll.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets avoid = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(avoid.left, avoid.top, avoid.right, avoid.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        setContentView(scroll);
        scroll.requestApplyInsets();
        heading(title);
        body.requestFocus();
    }

    private void heading(String title) {
        TextView heading = label(body, title);
        heading.setTextSize(24);
        heading.setTextColor(INK);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
    }

    private TextView label(LinearLayout parent, String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(MUTED);
        view.setTextSize(15);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(12);
        parent.addView(view, params);
        return view;
    }

    private void hint(String text) { label(body, text); }

    private EditText labeledInput(String label, String hint, boolean secret, int length) {
        TextView fieldLabel = label(body, label);
        EditText input = input(hint, secret, length);
        body.addView(input);
        fieldLabel.setLabelFor(input.getId());
        return input;
    }

    private EditText input(String hint, boolean secret, int length) {
        EditText field = new EditText(this) {
            @Override public boolean onTextContextMenuItem(int id) {
                if (id == android.R.id.copy || id == android.R.id.cut || id == android.R.id.shareText) return true;
                return super.onTextContextMenuItem(id);
            }
        };
        field.setId(View.generateViewId());
        field.setSingleLine(true);
        field.setHint(hint);
        field.setInputType(InputType.TYPE_CLASS_TEXT | (secret
                ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        field.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setSaveEnabled(false);
        field.setFreezesText(false);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(length)});
        field.setMinHeight(dp(48));
        return field;
    }

    private static char[] copy(EditText input) {
        Editable text = input.getText();
        char[] result = new char[text.length()];
        text.getChars(0, text.length(), result, 0);
        return result;
    }

    private Button button(LinearLayout parent, String title, boolean primary, Runnable action) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(title);
        button.setTextColor(primary ? Color.WHITE : ACCENT);
        if (primary) button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        button.setMinimumHeight(dp(48));
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        parent.addView(button, params);
        return button;
    }

    private void showSecureDialog(AlertDialog dialog) {
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (Build.VERSION.SDK_INT >= 31) dialog.getWindow().setHideOverlayWindows(true);
        dialog.show();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private void notifyUser(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
}
