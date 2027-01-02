# Enhance images in Kazuma

Open a chapter, tap the page to show the controls, then open **Reader settings → Custom filter → Enhance images**. The setting starts at **Off** and applies across series. Choose **Off** again to return to the original pages.

## Choose a mode

| Mode | When to try it | What to check |
| --- | --- | --- |
| Light | A small scan looks soft when enlarged. | Check lettering. Light uses less battery than the other enhancement modes. |
| Balanced | You see blocky compression marks around outlines or in colour gradients. | Compare textures and colours, which can shift slightly. |
| Strong | Lines break up when you zoom into a low-resolution drawing. | Check small text, shading dots and fine strokes. Redrawing can change them. |

A clean, high-resolution page may look best with enhancement off. Try a page with both lettering and detailed artwork before settling on a mode.

## Compare at the same zoom

Open the reader controls and look above the page navigator. Once the label says **Enhanced**, tap it to switch versions or hold it to see the original until you release. You can also add **Compare with original** to the bottom bar.

The label describes what happened to this page. For example, Balanced can clean a page without enlarging it. A progress bar appears during longer jobs. You can keep reading while Kazuma prepares the next pages. It pauses while you scroll, zoom or turn a page, then carries on.

## Why a page stays original

- **Enough resolution** means the image already fits the current view. Zoom in to have Kazuma check again, or tap **Enhance anyway** where offered. Large pages can take considerably longer.
- **Original size** keeps the page at its original display size. Depending on the mode, Kazuma may skip it or only clean up compression marks.
- **Paused** means the device is hot, battery saver is on or memory is low. Processing can resume when conditions improve.
- Animated images, HDR images, transparent pages and images above the size limit may be skipped. If the original fails to decode, use **Retry** when available.

## Hardware and privacy

Use the arm64-v8a or x86_64 build, or the universal APK running in 64-bit mode. Enhancement is unavailable in 32-bit builds.

**WebGPU is optional.** The high quality renderer controls how pages are displayed. Enhancement processes images separately using Vulkan when available, with a CPU fallback. You can leave your renderer and shader settings unchanged.

Kazuma processes pages locally and caches enhanced copies. It leaves downloaded files unchanged. Large pages and long strips can take several seconds and use extra memory and battery. If pages regularly finish after you turn them, try Light or switch enhancement off.
