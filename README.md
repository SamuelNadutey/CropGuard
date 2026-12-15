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

- **Architecture:** EfficientNet-B0 (squeeze-and-excitation blocks, swish activations), with ImageNet-style normalization built into the graph
- **Training:** Transfer learning with TensorFlow Lite Model Maker on a custom dataset of Ghanaian crop images
- **Quantization:** Post-training dynamic-range quantization — weights are stored as INT8 and activations stay in FP32, reducing the model to ~4.6 MB
- **Accuracy:** see the training notebook in `training/` for the dataset split, test accuracy and per-class confusion matrix
- **Input:** 224 × 224 × 3 (RGB)
- **Output:** 17-class softmax probability vector (renormalized over the selected crop's classes in the app)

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
