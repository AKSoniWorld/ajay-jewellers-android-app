package com.kriyaniti.Expense.activity;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.utils.Mobile;

/** Signs in with the same mobile number and password as the ERP. The shop's own ERP address is built in and stays out of the way. */
public class LoginActivity extends AppCompatActivity {

    private static final String SERVER_OPEN = "server_open";

    private EditText mobile, password, server;
    private TextView error, serverChange;
    private View serverBox;
    private Button button;
    private ProgressBar progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getSupportActionBar() != null) getSupportActionBar().hide();
        setContentView(R.layout.activity_login);

        mobile = findViewById(R.id.login_mobile);
        password = findViewById(R.id.login_password);
        server = findViewById(R.id.login_server);
        serverBox = findViewById(R.id.login_server_box);
        serverChange = findViewById(R.id.login_server_change);
        error = findViewById(R.id.login_error);
        button = findViewById(R.id.login_button);
        progress = findViewById(R.id.login_progress);

        Erp erp = Erp.get(this);
        String own = getString(R.string.erp_default_url), url = erp.session.baseUrl();
        if (savedInstanceState == null) {
            mobile.setText(erp.session.lastMobile());
            server.setText(url.isEmpty() ? own : url);
        }
        // the address is shown only where somebody has to look at it: none is built in, or this phone uses another one
        boolean open = own.isEmpty() || (!url.isEmpty() && !url.equals(own));
        showServer(savedInstanceState == null ? open : savedInstanceState.getBoolean(SERVER_OPEN, open));
        serverChange.setText(getString(R.string.login_server_change, own.replace("https://", "")));
        serverChange.setOnClickListener(v -> {
            showServer(true);
            server.requestFocus();
        });
        int waiting = erp.db.countWaiting();
        if (waiting > 0) error.setText(waiting == 1 ? "1 bill is waiting to be sent. Sign in to send it." : waiting + " bills are waiting to be sent. Sign in to send them.");
        button.setOnClickListener(v -> signIn());
    }

    private void showServer(boolean open) {
        serverBox.setVisibility(open ? View.VISIBLE : View.GONE);
        serverChange.setVisibility(open ? View.GONE : View.VISIBLE);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean(SERVER_OPEN, serverBox.getVisibility() == View.VISIBLE);
    }

    private void signIn() {
        final String m = Mobile.clean(mobile.getText().toString()), p = password.getText().toString(), s = server.getText().toString();
        if (!Mobile.ok(m)) {
            error.setText(m.isEmpty() ? "Enter the mobile number used in the ERP" : Mobile.problem(m));
            return;
        }
        if (p.isEmpty()) {
            error.setText("Enter the password");
            return;
        }
        busy(true);
        final Erp erp = Erp.get(this);
        erp.run(() -> {
            erp.signIn(s, m, p);
            return true;
        }, new Erp.Callback<Boolean>() {
            @Override
            public void onDone(Boolean ok) {
                if (isFinishing()) return;
                startActivity(new Intent(LoginActivity.this, Dashboard.class));
                finish();
            }

            @Override
            public void onError(String message) {
                if (isFinishing()) return;
                busy(false);
                error.setText(message);
            }
        });
    }

    private void busy(boolean on) {
        if (on) error.setText("");
        button.setEnabled(!on);
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
    }
}
