# Bring these across from SkinCancerDetectorHackathon

I could not include these because they are yours, not mine — binaries and layouts that only exist in
the old repository. Copy each to the path shown, then delete this file.

| From the old repo | To here |
|---|---|
| `app/src/main/ml/cancermodel.tflite` | `app/src/main/ml/cancermodel.tflite` *(retrain first — see below)* |
| `app/src/main/res/layout/activity_main.xml` | same path |
| `app/src/main/res/layout/activity_skin_cancer.xml` | same path |
| `app/src/main/res/values/strings.xml` | same path — then merge in `app/src/main/res/xml/strings_to_merge.xml` and delete that file |
| `app/src/main/res/values/colors.xml`, `themes.xml` | same paths |
| `app/src/main/res/values-night/themes.xml` | same path |
| `app/src/main/res/mipmap-*/` (all icons) | same paths |
| `app/src/main/res/drawable*/` | same paths |
| `app/proguard-rules.pro` | same path |
| `gradle/wrapper/gradle-wrapper.jar` | same path |
| `gradlew`, `gradlew.bat`, `settings.gradle` | repo root |
| `SkinSight_CNN_PyTorch.ipynb` | `notebooks/SkinSight_CNN_PyTorch.ipynb` |

Then overwrite `gradle/wrapper/gradle-wrapper.properties` with the one in this repo's root
(`gradle-wrapper.properties`) and move it into `gradle/wrapper/`.

**Do NOT bring across:**
- `.idea/` — IDE settings, already in `.gitignore`
- `SkinSight.zip` — a zip of the repo, inside the repo

**Retrain before committing the model.** The old `cancermodel.tflite` carries a phantom
`.ipynb_checkpoints` class. Run `tools/retrain_fix_labels.py` against your training image folder,
retrain, re-export, and commit the clean four-class model. Shipping the old one publicly is
different from having it in a hackathon repo.

Also update `settings.gradle` so the project name reads `SkinSight`.
