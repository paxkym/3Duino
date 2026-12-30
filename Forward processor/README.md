# 3DS Cartridge Tools

The cartridge reader uses STM8 firmware and the Java CLI/GUI; no scripting runtime is needed for cartridge communication.

From the repository root, use:

- `bash tools/dev.sh java-build` to compile the Java program and run its tests.
- `bash tools/dev.sh java-gui [PORT]` to open the cartridge downloader window.
- `bash tools/dev.sh java-info [PORT]` to reset the cartridge and display live metadata.
- `bash tools/dev.sh java-read-first-4k [PORT]` to test a bounded ROM read.
- `bash tools/dev.sh java-read-first-8k [PORT]` to read and CRC-check the first 8 KiB.
- `bash tools/dev.sh firmware-monitor [SECONDS]` to capture serial output, or run it without a duration for an interactive monitor.
- `bash tools/dev.sh java-read-all [PORT] [OUTPUT]` to download the full image.

The firmware is built and uploaded with `bash tools/dev.sh firmware-build` and `bash tools/dev.sh firmware-upload`.

The GUI lets you select the serial port and output file, and shows download progress, speed, and ETA. It displays the cartridge title and icon as their SMDH data arrives. If the output already exists, choose Resume to continue a matching image or Restart to replace it. Resume checks the live cartridge header and the last complete block, removes incomplete or invalid trailing data, and scans the existing prefix for title and icon metadata. Earlier complete blocks are retained without being reread. The CLI resumes a matching existing output by default. It uses the same CRC-checked reader as the GUI, including live InitialData and the NCSD reserved gap.

Java verifies each 512-byte ROM block against the cartridge's CRC-32/IEEE trailer before using it. The checksum is calculated over the plaintext block; the four-byte trailer is decrypted as part of the same stream and accepted in either byte order. If the raw four-byte wire trailer is exactly `00000000`, the block is accepted without CRC verification and a warning is emitted; other mismatches remain failures. After ten failed read attempts for one block, the reader closes and reopens the serial connection, performs a fresh cartridge handshake, and retries the same ROM offset. A block is never written until it passes CRC verification or the all-zero raw-trailer exception applies.
