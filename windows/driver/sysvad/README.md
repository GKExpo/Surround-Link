# SurroundLink Virtual Audio Device (`SurroundLinkVAD`) — WDK Driver Scaffold

This directory contains the architecture plan, template INF, and licensing notice for SurroundLink by STC's planned proprietary kernel-mode virtual audio endpoint derived from Microsoft's **SysVAD** sample.

**Important Safety & Security Notice:**
- This scaffold is **NOT** compiled or installed onto the host PC.
- Consumer Windows 11 systems enforce Kernel-Mode Code Signing (KMCS), Secure Boot, and HVCI (Memory Integrity).
- Never enable `bcdedit /set testsigning on`, disable Secure Boot, or bypass Driver Signature Enforcement on the owner's or end user's workstation.
- Kernel builds and early tests must occur inside an isolated Windows 11 VM or once **EV Code Signing + Microsoft Hardware Dev Center Attestation Signing** is complete.

See `../../docs/VIRTUAL_AUDIO_DEVICE.md` for full build prerequisites, PortCls/WaveRT design, IPC ring specification, signing blockers, and third-party driver licensing rules.
