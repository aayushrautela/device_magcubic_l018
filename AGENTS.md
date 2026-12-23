# Agent notes

- This device builds a 32-bit userspace: `TARGET_ARCH := arm` and `TARGET_CPU_ABI := armeabi-v7a` in `BoardConfig.mk`. Prebuilt native libraries must be the **armeabi-v7a** variants - never arm64-v8a, even though the SoC is 64-bit capable.
