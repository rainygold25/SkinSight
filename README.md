# SkinSight — skin-lesion classification on-device

An Android app that photographs a skin lesion and classifies it across four categories —
basal cell carcinoma, squamous cell carcinoma, melanoma, and benign — using a transfer-learning
model that runs entirely on the phone, with no server and no network call.

**Peer-reviewed:** Kumar, S., Mandava, M., & Prasad, R. R. (2025). *SkinSight: An App Leveraging
Neural Networks for Skin Cancer Detection.* **International Journal of Pharma Medicine and
Biological Sciences, 14(3), 102–106.** Corresponding author. Triple-blind review.
[doi:10.18178/ijpmbs.14.3.102-106](https://doi.org/10.18178/ijpmbs.14.3.102-106)
Selected for **oral presentation at ICBCB 2025** (IEEE co-sponsored, Seoul National University).

> **This is not a medical device.** It cannot diagnose skin cancer and it cannot rule it out.
> It was built as a research project to study whether on-device transfer learning is accurate
> enough to encourage someone to see a dermatologist. See **Limitations** below.

---

## Demo
https://github.com/user-attachments/assets/c2390641-f89f-47e3-9ac5-51630ed9e5a8
<!-- Drag skin_cancer_app.mp4 into this spot in GitHub's README editor. Do not commit the
     file and link it - GitHub only plays video from the user-attachments URL that the editor
     generates when you drag it in. -->

---

## Results

Four architectures were trained on ISIC dermatoscopic images and compared on held-out test accuracy.

| Model | Mean test accuracy |
|---|---|
| ANN | 31.19% |
| Feed-forward NN | 64.20% |
| CNN (3 conv layers) | 73.58% |
| **Transfer learning (EfficientNet-Lite)** | **84.69%** (best trial 90.32%) |

The transfer-learning gain over the CNN is statistically significant: **t = 3.69, p = 0.021**.

**How the model was chosen.** Four EfficientNet-Lite variants were benchmarked on validation loss
rather than on accuracy alone, and every layer was fine-tuned. False negatives were weighted most
heavily, because a missed cancer costs more than a false alarm. The winning weights were converted
with the TensorFlow Lite Converter and embedded in the app, so inference runs on the phone and no
image ever leaves the device.

**Skin tone.** Most public skin-cancer datasets over-represent light skin, which is a known source
of bias in this task. Training data was balanced across skin tones to reduce it. This mitigates the
problem; it does not eliminate it.

---

## Engineering notes — what was wrong, and what I fixed

The version in the IJPMBS paper was a working research prototype. Reviewing it later as an engineer
rather than as an author, I found defects that the accuracy numbers had hidden. They are documented
here because the debugging is a more honest description of the project than the accuracy table is.

**The camera was never giving the model a real photograph.** The capture used
`ACTION_IMAGE_CAPTURE` without `EXTRA_OUTPUT` and read `data.getExtras().get("data")` — which
returns a thumbnail of roughly 100–200 px. The model's metadata expects a 300 × 300 input. So every
field prediction was made on a small thumbnail stretched up, not on the full-resolution image the
model was trained on. Fixed by writing the capture to a `FileProvider` URI, decoding it at a size
comfortably above the input resolution, and applying EXIF rotation before inference.

**The model had a phantom fifth class.** `labels.txt` inside the `.tflite` reads
`.ipynb_checkpoints, basal, benign, melanoma, squamous` — a Jupyter artefact directory had been
picked up as a class during training. Because the result was dispatched by four independent `if`
statements, a win by that phantom class matched none of them, so the screen kept the *previous*
photo's text while the "treatment" button appeared anyway. Fixed by filtering non-clinical labels at
inference, replacing the `if` chain with an exhaustive `switch`, and providing a script that strips
the junk directory so the model can be retrained as a genuine four-class problem.

**No confidence was ever shown.** The app displayed "Likely: Melanoma" identically at 0.98 and at
0.26, where chance across four classes is ~0.25. The result now carries its probability, and below a
threshold the app reports an inconclusive result instead of naming a cancer.

**Other fixes:** a guaranteed crash when the user backed out of the camera (null `Intent`,
unchecked); a 13 MB model loaded, run and closed on the main thread for every photo, now loaded once
and run on a background executor; a dereference of a null best-match; permission code requesting
`CAMERA`, which the manifest never declared, so the request was auto-denied and ignored; and
`allowBackup="true"` on an app that photographs skin.

---

## Limitations

- **Not a medical device, and not a diagnosis.** A negative result does not mean a lesion is safe.
- Trained on dermatoscopic images; phone photographs in ordinary lighting are a harder, different
  problem, and accuracy in the field is lower than the figures above.
- Four classes only. Any lesion outside those four is forced into one of them.
- Residual skin-tone bias from the underlying public datasets.
- **If a spot is new, changing, itching or bleeding, see a clinician regardless of what this says.**

---

## Stack

TensorFlow / Keras · TensorFlow Lite · EfficientNet-Lite · Python · Java (Android) · Gradle

## Run it

```bash
git clone https://github.com/rainygold25/SkinCancerDetectorHackathon.git
```
Open in Android Studio and run on a device with a camera. The model is bundled; nothing to download.

## Authors

Ranya Rajesh Prasad (corresponding author), Smriti Kumar, Meghana Mandava — Science REACH program,
Adlai E. Stevenson High School. Research conducted 2022–2025.
