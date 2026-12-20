# SkinSight — bug report and fixes

Reviewed: `github.com/rainygold25/SkinCancerDetectorHackathon` @ main
Files inspected: `SkinCancer.java`, `MainActivity.java`, `AndroidManifest.xml`, `app/build.gradle`,
root `build.gradle`, gradle wrapper, and the embedded metadata of `app/src/main/ml/cancermodel.tflite`.

---

## Blockers — the app gives wrong answers or crashes

### 1. The model has a phantom fifth class, and it silently corrupts results
The metadata inside `cancermodel.tflite` says *"Probabilities of the 5 labels respectively"*, and the
bundled `labels.txt` is:

```
.ipynb_checkpoints
basal
benign
melanoma
squamous
```

`.ipynb_checkpoints` is a Jupyter artefact folder that was sitting inside the training image
directory, so the trainer treated it as a class.

**Why this is worse than it looks.** In `onActivityResult` the result was dispatched by four
independent `if (cancerType.contains(...))` checks. When the winning label is `.ipynb_checkpoints`,
**none of them fire** — so `textViewResult` keeps the text from the *previous* photo, and because
`boolean isCancer = true;` was the default, the "Skin Cancer Treatment" button is shown anyway. The
user sees a stale result presented as a new one.

**Fixed two ways.** `SkinCancer.java` now ignores any label outside the four clinical classes and
falls through to an explicit inconclusive state. `retrain_fix_labels.py` removes the junk directory
so the model can be retrained as a genuine four-class problem.

### 2. The camera returned a thumbnail, so the model never saw the real photo
```java
Bitmap theImage = (Bitmap) data.getExtras().get("data");
```
`ACTION_IMAGE_CAPTURE` without `EXTRA_OUTPUT` returns a **thumbnail of roughly 100–200 px**. The
model's metadata states it expects **300 × 300** input. So every prediction in the field was made on
a small thumbnail stretched up to 300 × 300 — nothing like the full-resolution dermatoscopic images
it was trained on.

This is almost certainly the largest gap between the 84.69% reported in the paper and whatever the
app actually achieves on a phone. **Fixed:** the capture is written full-resolution to a
`FileProvider` URI, decoded with a sample size that keeps it well above 300 px, and EXIF-rotated
upright before inference.

### 3. Guaranteed crash when the user backs out of the camera
`onActivityResult` called `data.getExtras()` without checking `resultCode` or null. Press back in the
camera app and `data` is null → NullPointerException → crash. **Fixed** by moving to
`ActivityResultContracts.TakePicture`, which returns a boolean.

### 4. Dead permission code
The click handler requested `Manifest.permission.CAMERA`, but **the manifest never declared it**, so
the request is auto-denied — and the code launched the camera intent regardless of the answer.
`ACTION_IMAGE_CAPTURE` needs no CAMERA permission. **Fixed** by removing the block entirely rather
than declaring a permission the app does not need.

### 5. A 13 MB model loaded, run and closed on the main thread, for every photo
`Cancermodel.newInstance(this)` sat inside `isSkinCancer()`, which ran synchronously from
`onActivityResult`. **Fixed:** loaded once, inference on a single-thread executor, closed in
`onDestroy()`.

### 6. NullPointerException when the model returns nothing
`bestMatch` was initialised to `null` and dereferenced without a check. **Fixed.**

### 7. `isCancer` defaulted to `true`, and the branches could not reset it
An unrecognised label produced "cancer" plus stale text. **Fixed:** a `switch` where every path sets
every field.

### 8. No confidence was ever shown
"Skin Cancer Detected. Likely: Melanoma" was displayed whether the top score was 0.98 or 0.26. Over
four real classes, chance is ~0.25. **Fixed:** the score is displayed, and below a threshold the app
reports an inconclusive result instead of naming a cancer. *Tune `MIN_CONFIDENCE` against a held-out
set before release — do not ship my guessed 0.60.*

---

## Blockers for Google Play specifically

### 9. The applicationId is inside Google's namespace
`com.google.firebase.udacity.skincancerdetectorhackathon` — Play will reject any package under
`com.google.*`. **Fixed:** `io.github.rainygold25.skinsight`. This cannot be changed after first
publish, so get it right now.

### 10. `targetSdk 31` is far below Play's floor for new apps
Android 12. Play requires new submissions to target a recent API level and raises the bar every
August. **Fixed** to 35 — but check the current requirement in Play Console before you build.

### 11. Toolchain too old to build
AGP 7.0.4 with Gradle 7.0.2 will not build on a current JDK. **Fixed:** AGP 8.7.3, Gradle 8.9,
Java 17.

### 12. `allowBackup="true"` on an app that photographs skin
Lesion photos in the app cache could be copied into cloud backup. **Fixed:** backup disabled and
explicit `data_extraction_rules.xml` added.

### 13. `.tflite` could be compressed into the APK
Without `noCompress 'tflite'`, TFLite cannot memory-map the model. **Fixed** in `app/build.gradle`.

### 14. No privacy policy
Mandatory for Play, and doubly so for a camera + health app. **Draft provided** in
`PRIVACY_POLICY.md`; fill in the date and your contact email.

---

## Documentation errors that affect the paper, not just the code

### 15. The shipped model is **EfficientNet-Lite4**, not Lite3
The embedded metadata reads `efficientnet_lite4`. The IJPMBS paper and the README both state that
**EfficientNet-Lite3** was selected. The `.tflite` in this repository is a different architecture
from the one the publication describes.

I cannot tell from the repository alone which is correct — whether the paper reports Lite3 and a
Lite4 build was committed by mistake, or the reverse. **You should check this yourself**, because it
affects reproducibility of a peer-reviewed result, and an interviewer who unzips the model will see
the same string I did.

### 16. The input size in the README is wrong
README says images were "preprocessed to [244 × 244]". The model metadata says **300 × 300** —
which is the correct native input for EfficientNet-Lite4. (244 also looks like a typo for 224,
which is Lite0's size.)

### 17. Typos in user-facing medical text
"second most type of skin cancer" (missing "common"), "can come in various farms" → "forms",
"WE recommend". All corrected in the rewritten strings.

---

## Minor

- `startActivityForResult` deprecated → `ActivityResultLauncher`.
- Hard-coded UI strings in Java → moved to `strings.xml` (`strings_to_merge.xml`).
- Unused `tensorflow-lite-gpu 2.2.0` dependency, mismatched with support 0.1.0 → removed.
- `ACTION_VIEW` without `resolveActivity` could crash with no browser installed → guarded.
- `.idea/` and `SkinSight.zip` committed to the repository → add to `.gitignore`.
