"""Compatibility entry point for the checksum-gated host benchmark.
Use --model-id tiny.pt/base.pt and the hash-verified local manifest.
Default mode is Tamil speech → English translation. No downloads.
"""
from whisper_host_benchmark import main

if __name__ == "__main__":
    main()
