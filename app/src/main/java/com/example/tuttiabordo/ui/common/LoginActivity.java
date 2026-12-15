package com.example.tuttiabordo.ui.common;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.tuttiabordo.BuildConfig;
import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.AuthRepository;
import com.example.tuttiabordo.data.repository.RepositoryProvider;
import com.example.tuttiabordo.databinding.ActivityLoginBinding;
import com.example.tuttiabordo.model.UserRole;
import com.example.tuttiabordo.ui.driver.DriverTripSelectionActivity;
import com.example.tuttiabordo.ui.passenger.PassengerMainActivity;

/**
 * Activity di ingresso e selezione ruolo: consente ai Passeggeri di accedere in 1 tap senza account
 * e agli Autisti di autenticarsi tramite {@link AuthRepository} (JWT remoto o demo locale).
 * Se una sessione valida è già attiva in {@code TokenStore}/prefs, reindirizza subito alla home.
 */
public class LoginActivity extends AppCompatActivity {

    /** Credenziali demo Autista (coerenti con {@code LocalAuthRepository}), precompilate solo in debug. */
    private static final String DEMO_DRIVER_USERNAME = "autista";
    private static final String DEMO_DRIVER_PASSWORD = "unisa";

    private ActivityLoginBinding binding;
    private AuthRepository authRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        authRepository = RepositoryProvider.auth(this);

        // Se esiste già una sessione aperta, instrada subito alla home del ruolo
        UserRole savedRole = authRepository.getCurrentRole();
        if (savedRole != null) {
            navigateForRole(savedRole);
            return;
        }

        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.loginRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        binding.btnEnterPassenger.setOnClickListener(v -> {
            authRepository.enterAsPassenger();
            navigateForRole(UserRole.PASSENGER);
        });

        binding.btnLoginDriver.setOnClickListener(v -> attemptDriverLogin());

        // Precompila le credenziali demo solo nelle build di debug (demo/laboratorio):
        // in release i campi restano vuoti per non esporre credenziali nell'APK distribuito.
        if (BuildConfig.DEBUG && savedInstanceState == null) {
            binding.etDriverUsername.setText(DEMO_DRIVER_USERNAME);
            binding.etDriverPassword.setText(DEMO_DRIVER_PASSWORD);
        }
    }

    private void attemptDriverLogin() {
        String username = binding.etDriverUsername.getText() == null
                ? "" : binding.etDriverUsername.getText().toString();
        String password = binding.etDriverPassword.getText() == null
                ? "" : binding.etDriverPassword.getText().toString();

        binding.tvDriverError.setVisibility(View.GONE);
        // Disabilita il pulsante finché la chiamata asincrona di login non termina per evitare invii doppi.
        binding.btnLoginDriver.setEnabled(false);

        authRepository.loginDriverAsync(username, password, new AuthRepository.LoginCallback() {
            @Override
            public void onSuccess() {
                // Evita di manipolare le view se l'utente ha chiuso l'Activity durante la richiesta HTTP.
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                binding.btnLoginDriver.setEnabled(true);
                navigateForRole(UserRole.DRIVER);
            }

            @Override
            public void onInvalidCredentials() {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                binding.btnLoginDriver.setEnabled(true);
                binding.tvDriverError.setText(R.string.login_driver_invalid);
                binding.tvDriverError.setVisibility(View.VISIBLE);
            }

            @Override
            public void onNetworkError(String message) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                binding.btnLoginDriver.setEnabled(true);
                binding.tvDriverError.setText(R.string.login_driver_network_error);
                binding.tvDriverError.setVisibility(View.VISIBLE);
            }
        });
    }

    private void navigateForRole(UserRole role) {
        Intent intent = role == UserRole.DRIVER
                ? new Intent(this, DriverTripSelectionActivity.class)
                : new Intent(this, PassengerMainActivity.class);
        startActivity(intent);
        finish();
    }
}
