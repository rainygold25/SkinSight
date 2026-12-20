package io.github.rainygold25.skinsight;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;

import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    private static final String INFORMATION_URL = "https://www.skincancer.org/";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Button buttonSkinCancer = findViewById(R.id.button_skin_cancer);
        Button buttonInformation = findViewById(R.id.button_information);

        buttonSkinCancer.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, SkinCancer.class)));

        buttonInformation.setOnClickListener(v -> {
            // FIX: an implicit ACTION_VIEW with no browser installed used to crash the app.
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(INFORMATION_URL));
            if (i.resolveActivity(getPackageManager()) != null) startActivity(i);
        });
    }
}
