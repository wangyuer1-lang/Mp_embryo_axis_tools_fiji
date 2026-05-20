# Embryo Axis Tools for Fiji

Fiji/ImageJ plugin for detecting the Marchantia embryo axis from a 3D label/mask stack and previewing aligned stacks inside Fiji.

The plugin is designed as an interactive Fiji workflow:

1. Open image stacks in Fiji.
2. Detect the axis from a label/mask stack.
3. Preview the aligned label or raw stack in a new Fiji image window.
4. Save manually with Fiji's `File > Save As > Tiff...` only when needed.

It does not require output paths during alignment steps, so previewing cannot overwrite source TIFF files.

## Build

Requirements:

- Java 8 or newer
- Maven

Build the plugin jar:

```bash
mvn package
```

The jar is created at:

```text
target/embryo-axis-tools-fiji-0.1.0.jar
```

## Install In Fiji

Copy the jar into Fiji's `plugins` directory, then restart Fiji.

Example destination:

```text
Fiji.app/plugins/embryo-axis-tools-fiji-0.1.0.jar
```

After restart, open the plugin from:

```text
Plugins > Embryo Axis Tools
```

## Workflow

Open the relevant 3D TIFF stack or stacks in Fiji first.

### Step 1: Detect Axis

Use this step on a label/mask stack, not the raw grayscale image.

1. Select the label/mask image from the dropdown.
2. Set a sample ID, or leave it empty to use the image title.
3. Click `Detect + Preview`.

The plugin displays the detected axis directly in Fiji:

- axis line overlay
- base, midpoint, and top markers
- XY/XZ/YZ preview images
- in-memory axis result for later steps

`Save Results...` is optional. Use it only when you want to export axis JSON or preview TIFFs.

### Step 2: Align Label Preview

Use this to preview the label/mask stack after applying the detected axis transform.

1. Select the label/mask stack.
2. Choose interpolation:
   - `nearest` for labels and binary masks
   - `linear` only if you intentionally want grayscale-like interpolation
3. Adjust `Margin voxels` only if the rotated object is clipped.
4. Click `Align Label Preview`.

The result opens as a new Fiji image window. Save it manually with Fiji if needed.

### Step 3: Apply Transform Preview

Use this to apply the same transform to another stack with matching dimensions, typically raw grayscale data.

1. Select the raw/original image stack.
2. Choose interpolation:
   - `linear` for raw grayscale images
   - `nearest` for labels or masks
3. Click `Apply Transform Preview`.

The result opens as a new Fiji image window. Save it manually with Fiji if needed.

## Notes

- Step 1 expects non-zero voxels in the label/mask stack to represent embryo foreground.
- Step 2 and Step 3 use the transform currently held in memory from the latest detection/alignment.
- Step 3 expects the raw stack to match the label stack dimensions used for axis detection.
- 8-bit input remains 8-bit, 16-bit input remains 16-bit, and float input remains float.
- TIFF voxel calibration and display range are preserved where possible.

