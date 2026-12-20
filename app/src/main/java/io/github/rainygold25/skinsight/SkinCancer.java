package io.github.rainygold25.skinsight;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.rainygold25.skinsight.ml.Cancermodel;

import org.tensorflow.lite.support.image.TensorImage;
import org.tensorflow.lite.support.label.Category;

public class SkinCancer extends AppCompatActivity {

    private static final String TAG = "SkinSight";

    /**
     * FIX (bug 1): the model has FIVE output classes because ".ipynb_checkpoints" was picked up
     * as a class directory during training. Until the model is retrained, any label that is not
     * one of these four is treated as "no usable answer" rather than silently ignored.
     */
    private static final Set<String> CLINICAL_LABELS =
            new HashSet<>(Arrays.asList("basal", "benign", "melanoma", "squamous"));

    /**
     * FIX (bug 8): below this top-1 probability the app reports an inconclusive result instead of
     * naming a cancer. Four real classes means chance is ~0.25; anything near that is not a finding.
     * Tune this against a held-out set before release - do not leave it at a guessed value.
     */
    private static final float MIN_CONFIDENCE = 0.60f;

    private Button buttonPicture;
    private Button skinCancerPositive;
    private Button skinCancerNegative;
    private ImageView imageViewPicture;
    private TextView textViewResult;
    private TextView textViewDescription;
    private LinearLayout linearLayoutSkinCancer;

    private Uri pendingPhotoUri;
    private ActivityResultLauncher<Uri> takePicture;

    // FIX (bug 5): load the 13 MB model once, not on every photo, and never on the main thread.
    private Cancermodel model;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final String skinCancerTreatmentUrl =
            "https://www.cancer.gov/types/skin/patient/skin-treatment-pdq";
    private final String skinCancerPreventionUrl =
            "https://www.skincancer.org/skin-cancer-prevention/";

    // FIX: typos corrected ("second most common", "various forms", "WE" -> "We").
    private final String melanomaDesc = "Melanoma is the most severe type of skin cancer. It is less common than other types but grows and spreads quickly, so early diagnosis matters. Melanomas can appear as a pigmented mole or in other forms. Risk factors include fair skin, sun exposure and a weakened immune system. Please have this looked at by a clinician.";
    private final String basalDesc = "Basal cell carcinoma is the most common type of skin cancer. These tumours grow slowly and are usually treatable. Risk factors include chronic sun exposure, radiation therapy, fair skin, increasing age, immune-suppressing drugs, arsenic exposure and family history. Please have this looked at by a clinician.";
    private final String squamousDesc = "Squamous cell carcinoma is the second most common type of skin cancer and can take various forms. Early diagnosis reduces risk; given time to spread it can destroy nearby tissue. Risk factors include UV radiation and other agents that cause DNA mutations in squamous cells. Please have this looked at by a clinician.";
    private final String benignDesc = "This image did not match the cancerous patterns this model was trained on. That is not a clean bill of health: skin cancer is the most common cancer, and this app cannot rule it out. If this spot is new, changing, itching or bleeding, see a clinician.";
    private final String inconclusiveDesc = "The model was not confident enough about this image to report anything. Common causes are poor lighting, blur, or the lesion being too far from the camera. Retake the photo in bright, even light with the spot filling most of the frame. If you are worried about this spot, see a clinician regardless of what this app says.";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_skin_cancer);

        buttonPicture = findViewById(R.id.button_Picture);
        imageViewPicture = findViewById(R.id.imageView_PhotoSlot);
        textViewResult = findViewById(R.id.textView_Result);
        textViewDescription = findViewById(R.id.textView_Description);
        linearLayoutSkinCancer = findViewById(R.id.linear_layout_skin_cancer);

        skinCancerPositive = new Button(this);
        skinCancerPositive.setText(R.string.action_treatment);
        skinCancerPositive.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        skinCancerPositive.setOnClickListener(v -> openUrl(skinCancerTreatmentUrl));

        skinCancerNegative = new Button(this);
        skinCancerNegative.setText(R.string.action_prevention);
        skinCancerNegative.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        skinCancerNegative.setOnClickListener(v -> openUrl(skinCancerPreventionUrl));

        clearResult();

        /*
         * FIX (bug 2): the old code used ACTION_IMAGE_CAPTURE without EXTRA_OUTPUT and read
         * data.getExtras().get("data"). That returns a THUMBNAIL of roughly 100-200 px, which was
         * then stretched to the model's 300x300 input. The model was trained on full-resolution
         * dermatoscopic images, so in production it was classifying a blurry upscale. This writes
         * the full-resolution capture to a file and reads it back.
         *
         * FIX (bug 3): TakePicture returns a boolean, so a cancelled capture can no longer
         * dereference a null Intent and crash.
         *
         * FIX (bug 4): the old permission block requested CAMERA, which was never declared in the
         * manifest, so the request was auto-denied and the code proceeded anyway - dead code.
         * ACTION_IMAGE_CAPTURE delegates to the camera app and needs no CAMERA permission here.
         */
        takePicture = registerForActivityResult(
                new ActivityResultContracts.TakePicture(),
                success -> {
                    if (!success || pendingPhotoUri == null) {
                        clearResult();
                        return;
                    }
                    classify(pendingPhotoUri);
                });

        buttonPicture.setOnClickListener(v -> {
            try {
                File dir = new File(getCacheDir(), "captures");
                if (!dir.exists() && !dir.mkdirs()) {
                    throw new IOException("could not create capture directory");
                }
                File photo = new File(dir, "lesion.jpg");
                pendingPhotoUri = FileProvider.getUriForFile(
                        this, getPackageName() + ".fileprovider", photo);
                textViewResult.setText(R.string.status_working);
                textViewDescription.setText("");
                takePicture.launch(pendingPhotoUri);
            } catch (IOException e) {
                Log.e(TAG, "capture setup failed", e);
                showError();
            }
        });
    }

    private void classify(Uri uri) {
        worker.execute(() -> {
            Bitmap bitmap = null;
            Result result = null;
            try {
                bitmap = loadUpright(uri);
                result = runModel(bitmap);
            } catch (Exception e) {
                Log.e(TAG, "inference failed", e);
            }
            final Bitmap shown = bitmap;
            final Result finalResult = result;
            ui.post(() -> {
                if (shown != null) imageViewPicture.setImageBitmap(shown);
                if (finalResult == null) showError();
                else render(finalResult);
            });
        });
    }

    /** Decodes the captured file at a sane size and applies the EXIF rotation. */
    private Bitmap loadUpright(Uri uri) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        int sample = 1;
        // Keep well above the model's 300x300 input so the resize is a downscale, never an upscale.
        while (bounds.outWidth / (sample * 2) >= 600 && bounds.outHeight / (sample * 2) >= 600) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap bitmap;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(in, null, opts);
        }
        if (bitmap == null) throw new IOException("could not decode captured image");

        int rotation = 0;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in != null) {
                int o = new ExifInterface(in).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (o == ExifInterface.ORIENTATION_ROTATE_90) rotation = 90;
                else if (o == ExifInterface.ORIENTATION_ROTATE_180) rotation = 180;
                else if (o == ExifInterface.ORIENTATION_ROTATE_270) rotation = 270;
            }
        } catch (IOException ignored) { }
        if (rotation != 0) {
            Matrix m = new Matrix();
            m.postRotate(rotation);
            bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), m, true);
        }
        // The model's metadata expects an RGB uint8 image; make the config explicit.
        if (bitmap.getConfig() != Bitmap.Config.ARGB_8888) {
            bitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false);
        }
        return bitmap;
    }

    private static final class Result {
        final String label;
        final float score;
        Result(String label, float score) { this.label = label; this.score = score; }
    }

    private synchronized Result runModel(Bitmap bitmap) throws IOException {
        if (model == null) model = Cancermodel.newInstance(getApplicationContext());

        TensorImage image = TensorImage.fromBitmap(bitmap);
        Cancermodel.Outputs outputs = model.process(image);
        List<Category> probabilities = outputs.getProbabilityAsCategoryList();

        if (probabilities == null || probabilities.isEmpty()) {
            // FIX (bug 6): the old code would NPE here on bestMatch.getLabel().
            throw new IOException("model returned no categories");
        }

        Category best = null;
        for (Category c : probabilities) {
            String label = c.getLabel() == null ? "" : c.getLabel().trim().toLowerCase(Locale.US);
            Log.d(TAG, "class " + label + " = " + c.getScore());
            // Skip the ".ipynb_checkpoints" phantom class entirely.
            if (!CLINICAL_LABELS.contains(label)) continue;
            if (best == null || c.getScore() > best.getScore()) best = c;
        }
        if (best == null) throw new IOException("no clinical class in model output");

        return new Result(best.getLabel().trim().toLowerCase(Locale.US), best.getScore());
    }

    /**
     * FIX (bug 7): the old code used a chain of independent ifs with isCancer defaulting to TRUE.
     * If no branch matched, the previous photo's text stayed on screen and the treatment button
     * appeared anyway - a stale result presented as a new one. Every path now sets every field.
     */
    private void render(Result r) {
        linearLayoutSkinCancer.removeView(skinCancerPositive);
        linearLayoutSkinCancer.removeView(skinCancerNegative);

        if (r.score < MIN_CONFIDENCE) {
            textViewResult.setText(R.string.result_inconclusive);
            textViewDescription.setText(inconclusiveDesc);
            linearLayoutSkinCancer.addView(skinCancerNegative);
            return;
        }

        String confidence = String.format(Locale.US, " (%.0f%% confidence)", r.score * 100f);

        switch (r.label) {
            case "benign":
                textViewResult.setText(getString(R.string.result_benign) + confidence);
                textViewDescription.setText(benignDesc);
                linearLayoutSkinCancer.addView(skinCancerNegative);
                break;
            case "melanoma":
                textViewResult.setText(getString(R.string.result_melanoma) + confidence);
                textViewDescription.setText(melanomaDesc);
                linearLayoutSkinCancer.addView(skinCancerPositive);
                break;
            case "basal":
                textViewResult.setText(getString(R.string.result_basal) + confidence);
                textViewDescription.setText(basalDesc);
                linearLayoutSkinCancer.addView(skinCancerPositive);
                break;
            case "squamous":
                textViewResult.setText(getString(R.string.result_squamous) + confidence);
                textViewDescription.setText(squamousDesc);
                linearLayoutSkinCancer.addView(skinCancerPositive);
                break;
            default:
                textViewResult.setText(R.string.result_inconclusive);
                textViewDescription.setText(inconclusiveDesc);
                linearLayoutSkinCancer.addView(skinCancerNegative);
        }
    }

    private void clearResult() {
        textViewResult.setText("");
        textViewDescription.setText("");
        linearLayoutSkinCancer.removeView(skinCancerPositive);
        linearLayoutSkinCancer.removeView(skinCancerNegative);
    }

    private void showError() {
        textViewResult.setText(R.string.result_retake);
        textViewDescription.setText(inconclusiveDesc);
        linearLayoutSkinCancer.removeView(skinCancerPositive);
        linearLayoutSkinCancer.removeView(skinCancerNegative);
    }

    private void openUrl(String url) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        if (i.resolveActivity(getPackageManager()) != null) startActivity(i);
    }

    @Override
    protected void onDestroy() {
        // FIX: the model used to be closed inside the inference method and reopened per photo.
        worker.shutdown();
        if (model != null) { model.close(); model = null; }
        super.onDestroy();
    }
}
