package com.englishomega.app.models

/**
 * Verified starter models for an English-first, on-device tutor.
 * Qwen and Whisper hashes are pinned to the published Hugging Face file revisions.
 * Kokoro is distributed by the official sherpa-onnx release; its extracted file
 * layout is validated by OfflineModelInstaller because upstream does not publish
 * a SHA-256 for the complete tarball in the model guide.
 */
object ModelCatalog {
    val llama = OfflineModelSpec(
        kind = OfflineModelKind.LLAMA_GGUF,
        url = "https://huggingface.co/bartowski/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/Qwen2.5-0.5B-Instruct-Q4_K_M.gguf",
        fileName = "Qwen2.5-0.5B-Instruct-Q4_K_M.gguf",
        sha256 = "6eb923e7d26e9cea28811e1a8e852009b21242fb157b26149d3b188f3a8c8653",
        maxBytes = 650L * 1024 * 1024
    )

    val whisper = OfflineModelSpec(
        kind = OfflineModelKind.WHISPER,
        url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/fb5ed9369c26eaf08392504d8446da431e0fffb9/ggml-tiny.en.bin",
        fileName = "ggml-tiny.en.bin",
        sha256 = "921e4cf8686fdd993dcd081a5da5b6c365bfde1162e72b08d75ac75289920b1f",
        maxBytes = 160L * 1024 * 1024
    )

    val kokoro = OfflineModelSpec(
        kind = OfflineModelKind.KOKORO_ZIP,
        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-en-v0_19.tar.bz2",
        fileName = "kokoro-en-v0_19.tar.bz2",
        maxBytes = 1024L * 1024 * 1024
    )

    const val kokoroLexiconUrl =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/lexicon-en-us.txt"
}
