# CropGuard

An offline-first Android application for crop disease diagnosis, built for farmers in connectivity-limited regions of Ghana. CropGuard uses an on-device, 8-bit-weight quantized deep learning model to identify diseases in **cashew**, **cassava**, and **maize** from leaf images, and provides actionable treatment recommendations sourced from Ghanaian agricultural authorities.

---

## Features

- **Fully offline** — no internet required after installation. The TFLite model runs entirely on-device.
- **17 conditions detected** across 3 crops (cashew, cassava, maize), including healthy states.
- **Camera & gallery input** — capture a leaf photo or pick from gallery.
- **Treatment recommendations** — verified protocols from COCOBOD/CRIG (cashew), IITA/CSIR-CRI (cassava), and MOFA PPRSD (maize).
- **Crop-aware diagnosis** — predictions are restricted to the conditions of the crop the farmer selects, so a maize photo is never labelled as a cashew disease.
- **Confidence scoring** — shows prediction confidence with a visual ring indicator. Low-confidence results, or photos the model doesn't recognise as the chosen crop, trigger an uncertainty screen advising the farmer to re-scan or consult an extension officer.
- **Explainable results** — an on-device occlusion heatmap highlights the parts of the leaf that most influenced the diagnosis.

## Supported Conditions

| Crop | Conditions |
|------|-----------|
| **Cashew** | Anthracnose, Gummosis, Leaf Miner, Red Rust, Healthy |
| **Cassava** | Bacterial Blight, Brown Spot, Green Mite, Mosaic, Healthy |
| **Maize** | Fall Armyworm, Grasshopper, Leaf Beetle, Leaf Blight, Leaf Spot, Streak Virus, Healthy |

---

## Architecture

```
┌──────────────┐     ┌──────────────┐     ┌──────────────┐
│ MainActivity │────►│CaptureActivity│────►│ResultActivity │
│  (Crop Grid) │     │ (Camera/     │     │ (Diagnosis + │
│              │     │  Gallery)    │     │  Treatment)  │
└──────────────┘     └──────┬───────┘     └──────────────┘
                            │                     ▲
                            ▼                     │
                     ┌──────────────┐      ┌──────┴───────┐
                     │  Classifier  │─────►│TreatmentData │
                     │ (TFLite INT8)│      │ (Protocols)  │
                     └──────────────┘      └──────────────┘
```

- **Classifier.java** — Loads the quantized EfficientNet-B0 model (`.tflite`) once per app process, preprocesses 224×224 RGB input (raw 0–255 values; the model normalizes internally), runs inference with TensorFlow Lite on 4 CPU threads, restricts the result to the selected crop's classes, and computes occlusion heatmaps for explanations.
- **TreatmentData.java** — Maps model output labels to human-readable disease descriptions and treatment protocols verified by Ghanaian agricultural authorities.
- **UncertainActivity.java** — Handles low-confidence predictions, advising re-scan or expert consultation.

---

## Tech Stack

| Layer | Technology |
|-------|-----------|
| **Language** | Java |
| **ML Runtime** | TensorFlow Lite (Google AI Edge LiteRT 1.0.1) |
| **Model** | EfficientNet-B0, dynamic-range quantized (8-bit weights, float activations, ~4.6 MB) |
| **Camera** | Android Camera2 API |
| **Min SDK** | Android 8.0 (API 26) |
| **Target SDK** | Android 15 (API 36) |
| **Build** | Gradle (Kotlin DSL) |

---

## Getting Started

### Prerequisites

- Android Studio Hedgehog (2023.1) or later
- Android device or emulator running API 26+

### Build & Run

1. Clone the repository:
   ```bash
   git clone https://github.com/samuelnadutey/cropguard.git
   ```

2. Open the project in Android Studio.

3. Sync Gradle and build.

4. Run on a physical device (recommended for camera testing) or emulator.

### Install from APK

A pre-built APK is available for direct installation on Android devices — sideload via USB or file transfer.

---

## Model Details

- **Architecture:** EfficientNet-B0 pretrained on ImageNet, with a new 17-class head (global average pooling, dropout 0.3, softmax). Normalization is built into the graph, so the app feeds raw 0–255 RGB values.
- **Dataset:** the raw (non-augmented) CCMT crop pest and disease dataset, photographed on farms in Ghana in late 2022 ([Mensah et al., *Data in Brief* 49, 2023](https://doi.org/10.1016/j.dib.2023.109306), CC0). The cashew, cassava and maize classes give 19,415 images across 17 classes; tomato is excluded.
- **Split:** stratified 70 / 15 / 15 train / validation / test, fixed seed.
- **Training:** two stages in Keras. First the head is trained on a frozen backbone, then the top 40 backbone layers are fine-tuned at a low learning rate. Augmentation (flips, rotation, zoom, brightness, contrast) and inverse-frequency class weights counter the class imbalance (maize healthy has 208 images, cassava bacterial blight 2,614).
- **Input / output:** 224 × 224 × 3 RGB in; a 17-class softmax out, renormalized in the app over the selected crop's classes.

### Results on the held-out test set (2,916 images)

| Model | Size | Test accuracy |
|---|---|---|
| Keras, FP32 | ~15.5 MB | 90.16% |
| **TFLite, dynamic-range (shipped)** — INT8 weights, FP32 activations | **4.36 MB** | **90.09%** |
| TFLite, full INT8 (weights and activations) | 4.70 MB | 86.28% |

Macro F1 is 0.898. Dynamic-range quantization cuts the model to about a quarter of its size for a 0.07-point accuracy loss, which is why the app ships it. Full INT8 lost 3.9 points. EfficientNet-B0's swish activations and squeeze-and-excitation blocks are known to quantize poorly, and only 200 images were used for calibration.

The weakest classes are maize leaf spot (F1 0.72) and maize leaf blight (F1 0.75), which are often confused with each other, and maize healthy (precision 0.66, from only 32 test images).

![Confusion matrix on the test set](docs/confusion_matrix.png)

Gradient saliency maps from the notebook show which pixels drive each prediction:

![Saliency samples](docs/saliency_samples.jpg)

### Limitations

- The test images come from the same collection campaign as the training images, so 90% is an in-distribution figure. Accuracy on farmers' own phone photos, with different lighting, backgrounds and cameras, has not been measured yet.
- The 0.60 confidence and 0.50 crop-match thresholds in the app are provisional and have not yet been calibrated on the validation set.

The full pipeline is in [`training/cropguard_training.ipynb`](training/cropguard_training.ipynb).

---

## Project Structure

```
app/src/main/
├── java/com/cropguard/app/
│   ├── MainActivity.java        # Home screen with crop selection grid
│   ├── CaptureActivity.java     # Camera/gallery image acquisition
│   ├── Classifier.java          # TFLite model loading & inference
│   ├── ResultActivity.java      # Diagnosis display & treatment info
│   ├── TreatmentData.java       # Disease → treatment protocol mapping
│   └── UncertainActivity.java   # Low-confidence result handling
│
├── assets/
│   ├── cropguard_model_dynamic.tflite   # Quantized model
│   └── labels.txt                       # 17 class labels
│
└── res/
    ├── layout/                  # Activity XML layouts
    └── drawable/                # UI assets, crop images, custom shapes

training/
└── cropguard_training.ipynb     # Data split, training, quantization, evaluation (Colab)

docs/
├── confusion_matrix.png         # Test-set confusion matrix
└── saliency_samples.jpg         # Gradient saliency examples
```

---

## Treatment Data Sources

All treatment protocols are sourced from recognized Ghanaian and international agricultural authorities:

- **Cashew:** COCOBOD / Cocoa Research Institute of Ghana (CRIG)
- **Cassava:** IITA / CSIR-Crops Research Institute (CRI)
- **Maize:** MOFA Plant Protection & Regulatory Services Directorate (PPRSD)

---

## License

This project was developed as a coursework project at KNUST. Feel free to use and adapt for academic and educational purposes.
