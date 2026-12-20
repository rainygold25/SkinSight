"""
FIX for bug 1 - the root cause, not the workaround.

The shipped cancermodel.tflite has FIVE output classes. Its bundled labels.txt reads:

    .ipynb_checkpoints
    basal
    benign
    melanoma
    squamous

".ipynb_checkpoints" is a Jupyter artefact directory that Keras/Model Maker picked up as a class
because it sat inside the training image folder. The Java fix in SkinCancer.java ignores that class
at inference time, which stops the app showing stale results - but the model still spends capacity
on a phantom class, and every accuracy figure was computed over a five-class problem.

Run this BEFORE retraining, then retrain and re-export.
"""
import os
import shutil
import sys

def clean(root: str) -> None:
    removed = []
    for dirpath, dirnames, _ in os.walk(root, topdown=True):
        for junk in [d for d in dirnames if d in (".ipynb_checkpoints", "__MACOSX", ".DS_Store")]:
            target = os.path.join(dirpath, junk)
            shutil.rmtree(target, ignore_errors=True)
            removed.append(target)
            dirnames.remove(junk)
    print(f"removed {len(removed)} junk directories")
    for r in removed:
        print("  ", r)

    classes = sorted(
        d for d in os.listdir(root)
        if os.path.isdir(os.path.join(root, d)) and not d.startswith(".")
    )
    print("\nclasses the trainer will now see:", classes)
    if len(classes) != 4:
        print(f"WARNING: expected 4 classes, found {len(classes)}", file=sys.stderr)
    for c in classes:
        n = len([f for f in os.listdir(os.path.join(root, c))
                 if f.lower().endswith((".jpg", ".jpeg", ".png"))])
        print(f"  {c:12s} {n:6d} images")

if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("usage: python retrain_fix_labels.py <path to training image root>")
    clean(sys.argv[1])
