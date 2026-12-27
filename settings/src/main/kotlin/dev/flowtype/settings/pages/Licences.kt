package dev.flowtype.settings.pages

/**
 * The open source work that ships in the app, for the licences page. THIRD_PARTY.md has the
 * versions; `AboutPagesTest` (`everyLicenceHasItsText`, `everyBundledFontIsListed`) checks each text exists and that every bundled font is listed.
 */
data class Licence(
    /** What it is. */
    val name: String,
    /** What Futhok uses it for. */
    val use: String,
    /** The licence's name. */
    val licence: String,
    /** Copyright or attribution line. */
    val notice: String,
    /** The licence text in the APK's assets, or null when [text] carries it. */
    val asset: String? = null,
    /** The licence text itself, for licences known by their address. */
    val text: String? = null,
)

private const val APACHE = "licences/apache-2.0.txt"

private fun creativeCommons(name: String, address: String) =
    "This work is licensed under the $name licence. A copy of the licence is at $address"

private fun font(name: String, copyright: String, file: String) = Licence(
    name = name,
    use = "Key font",
    licence = "SIL Open Font License 1.1",
    notice = copyright,
    asset = "fonts/$file-OFL.txt",
)

val LICENCES: List<Licence> = listOf(
    Licence(
        name = "AOSP LatinIME",
        use = "The typing engine, keyboard and suggestions, and parts of its English dictionary",
        licence = "Apache License 2.0",
        notice = "Copyright (c) 2008, The Android Open Source Project",
        asset = "licences/latinime-notice.txt",
    ),
    Licence(
        name = "Leipzig Corpora Collection",
        use = "Word frequencies, spellings and next-word pairs of the English dictionary",
        licence = "Creative Commons Attribution 4.0",
        notice = "English news (2024, 2025), web (2018) and Wikipedia (2016) corpora, Leipzig University. " +
            "D. Goldhahn, T. Eckart and U. Quasthoff: Building Large Monolingual Dictionaries at the " +
            "Leipzig Corpora Collection: From 100 to 200 Languages. LREC 2012. Changes: words counted " +
            "and filtered into a dictionary.",
        text = creativeCommons("Creative Commons Attribution 4.0 International", "https://creativecommons.org/licenses/by/4.0/"),
    ),
    Licence(
        name = "List of Dirty, Naughty, Obscene and Otherwise Bad Words",
        use = "Marking words the keyboard doesn't suggest while Block offensive words is on",
        licence = "Creative Commons Attribution 4.0",
        notice = "Shutterstock, English list. Changes: used to mark dictionary words.",
        text = creativeCommons("Creative Commons Attribution 4.0 International", "https://creativecommons.org/licenses/by/4.0/"),
    ),
    font("Space Grotesk", "Copyright 2020 The Space Grotesk Project Authors", "SpaceGrotesk"),
    font("Space Mono", "Copyright 2016 The Space Mono Project Authors", "SpaceMono"),
    font("Inter", "Copyright 2020 The Inter Project Authors", "Inter"),
    font("Atkinson Hyperlegible", "Copyright 2020 Braille Institute of America, Inc.", "AtkinsonHyperlegible"),
    font("Nunito", "Copyright 2014 The Nunito Project Authors", "Nunito"),
    Licence(
        name = "Parakeet TDT 0.6B v3",
        use = "Voice model that turns speech into text, downloaded only if you ask",
        licence = "Creative Commons Attribution 4.0",
        notice = "NVIDIA. Converted to LiteRT by litert-community. Changes: none by Futhok.",
        text = creativeCommons("Creative Commons Attribution 4.0 International", "https://creativecommons.org/licenses/by/4.0/"),
    ),
    Licence(
        name = "Phonon 2.5 English",
        use = "Voice model used instead if Parakeet doesn't work on a phone",
        licence = "Creative Commons Attribution 4.0",
        notice = "FermionResearch, based on NVIDIA Parakeet TDT 0.6B v3. Converted to LiteRT by litert-community. Changes: none by Futhok.",
        text = creativeCommons("Creative Commons Attribution 4.0 International", "https://creativecommons.org/licenses/by/4.0/"),
    ),
    Licence(
        name = "Gemma 4 E2B",
        use = "Voice model that tidies up dictated text, downloaded only if you ask",
        licence = "Apache License 2.0",
        notice = "Google. Converted to LiteRT-LM by litert-community. Changes: none by Futhok.",
        asset = APACHE,
    ),
    Licence(
        name = "Fun-ASR-Nano",
        use = "Voice model that turns Chinese speech into text, downloaded only if you ask",
        licence = "Apache License 2.0",
        notice = "FunAudioLLM, Tongyi Lab, based on Qwen3-0.6B. Converted to LiteRT-LM by litert-community. Changes: none by Futhok.",
        asset = APACHE,
    ),
    Licence(
        name = "LibriSpeech",
        use = "The short recording that voice models are tested with",
        licence = "Creative Commons Attribution 4.0",
        notice = "V. Panayotov, G. Chen, D. Povey and S. Khudanpur: LibriSpeech, an ASR corpus based on public " +
            "domain audio books. ICASSP 2015. Recording 1221-135767-0005. Changes: converted to another audio format.",
        text = creativeCommons("Creative Commons Attribution 4.0 International", "https://creativecommons.org/licenses/by/4.0/"),
    ),
    Licence(
        name = "Silero VAD",
        use = "Tells speech from silence and noise while you dictate",
        licence = "MIT License",
        notice = "Copyright (c) 2020-present Silero Team. Version 5.1.2; its network is rewritten in Kotlin, with the same weights.",
        asset = "licences/silero-vad-mit.txt",
    ),
    Licence(
        name = "LiteRT and its samples",
        use = "Runs the speech models; the way they are read out is adapted from its speech sample",
        licence = "Apache License 2.0",
        notice = "Copyright Google LLC and The TensorFlow Authors",
        asset = APACHE,
    ),
    Licence(
        name = "LiteRT-LM",
        use = "Runs the model that tidies up text",
        licence = "Apache License 2.0",
        notice = "Copyright Google LLC",
        asset = APACHE,
    ),
    Licence(
        name = "Software inside LiteRT",
        use = "Libraries that LiteRT is built with",
        licence = "Several open source licences",
        notice = "As listed by LiteRT's makers",
        asset = "licences/litert-notices.txt",
    ),
    Licence(
        name = "Software inside LiteRT-LM",
        use = "Libraries that LiteRT-LM is built with",
        licence = "Several open source licences",
        notice = "As listed by LiteRT-LM's makers",
        asset = "licences/litertlm-notices.txt",
    ),
    Licence(
        name = "Unicode emoji data and CLDR",
        use = "The list of emoji, and the words that find them",
        licence = "Unicode License V3",
        notice = "Copyright © 1991-2026 Unicode, Inc.",
        asset = "licences/unicode-3.0.txt",
    ),
    Licence(
        name = "Gson",
        use = "A small library LiteRT-LM needs",
        licence = "Apache License 2.0",
        notice = "Copyright Google Inc.",
        asset = APACHE,
    ),
    Licence(
        name = "AndroidX and Jetpack Compose",
        use = "These settings screens and parts of the keyboard",
        licence = "Apache License 2.0",
        notice = "Copyright The Android Open Source Project",
        asset = APACHE,
    ),
    Licence(
        name = "Kotlin and kotlinx.coroutines",
        use = "The language these screens are written in",
        licence = "Apache License 2.0",
        notice = "Copyright JetBrains s.r.o. and Kotlin Programming Language contributors",
        asset = APACHE,
    ),
    Licence(
        name = "Guava (ListenableFuture), JetBrains annotations and JSpecify",
        use = "Small libraries the AndroidX libraries need",
        licence = "Apache License 2.0",
        notice = "Copyright The Guava Authors; JetBrains s.r.o.; The JSpecify Authors",
        asset = APACHE,
    ),
)
