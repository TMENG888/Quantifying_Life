package com.insight.quantlife.tests;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.view.WindowManager;
import org.json.JSONObject;
import java.lang.reflect.InvocationTargetException;

/** Uses synthetic identifiers without creating or decrypting credentials. */
public final class CredentialVaultEntryTest extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        ActivityMonitor monitor = addMonitor("com.insight.quantlife.CredentialVaultActivity", null, false);
        try {
            MainHost host = new MainHost(this);
            host.open();
            host.js("document.querySelector('.bottom-nav [data-page=records]').click()");
            host.js("(()=>{const button=document.querySelector('[data-action=open-credential-vault]');if(!button||button.textContent.trim()!=='')throw new Error('Vault entry must be icon-only');if(button.getAttribute('aria-label')!=='账号和密码'||button.title!=='账号和密码')throw new Error('Vault entry must retain its accessible name');button.click();})()");
            Activity list = requireVault(monitor);
            if (list.getIntent().getBooleanExtra("credentialAutoReveal", true)
                    || list.getIntent().hasExtra("credentialOpenId")) throw new AssertionError("List launched as direct reveal");
            runOnMainSync(list::finish);
            waitForIdleSync();

            try {
                host.call("openCredentialVault", new JSONObject().put("direct", true));
                throw new AssertionError("Direct reveal accepted an empty target");
            } catch (InvocationTargetException error) {
                if (!"账号平台无效".equals(error.getCause().getMessage())) throw error;
            }
            host.call("openCredentialVault", new JSONObject().put("id", "synthetic-vault-entry").put("direct", true));
            Activity targeted = requireVault(monitor);
            if (!targeted.getIntent().getBooleanExtra("credentialAutoReveal", false)
                    || !"synthetic-vault-entry".equals(targeted.getIntent().getStringExtra("credentialOpenId")))
                throw new AssertionError("Direct launch lost target or verification flag");
            runOnMainSync(targeted::finish);

            result.putString("stream", "PASS records lock opens the vault list, direct launch requires and retains its target\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("stream", "FAIL credential vault entry: " + error + "\n");
            finish(Activity.RESULT_CANCELED, result);
        } finally {
            removeMonitor(monitor);
        }
    }

    private Activity requireVault(ActivityMonitor monitor) {
        Activity activity = monitor.waitForActivityWithTimeout(5000);
        if (activity == null) throw new AssertionError("Credential vault did not open");
        if ((activity.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) == 0)
            throw new AssertionError("Credential vault is missing FLAG_SECURE");
        return activity;
    }
}
