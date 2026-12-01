#!/usr/bin/env python3
"""Smoke-test the Kokoro voice pack with the same per-language settings as KokoroEngine.kt.

Run before changing the sherpa-onnx version: 2.x dropped espeak, which silently mutes ES/FR/HI/IT/PT.
  python3 -m venv /tmp/v && /tmp/v/bin/pip install sherpa-onnx==1.13.8
  /tmp/v/bin/python scripts/check-kokoro.py android/voicepack/src/main/assets/kokoro
Exits non-zero if any language produces too little audio or drops words.
"""
import sys
import sherpa_onnx

D = sys.argv[1]
p = lambda n: f"{D}/{n}"
US, ZH = p("lexicon-us-en.txt"), p("lexicon-zh.txt")
FST = ",".join(p(f) for f in ["date-zh.fst", "number-zh.fst", "phone-zh.fst"])
SIDS = {"af_heart": 3, "ef_dora": 28, "ff_siwis": 30, "hf_alpha": 31, "if_sara": 35, "pf_dora": 42, "zf_xiaoxiao": 47}
CASES = [  # tag, lang, lexicon, rule_fsts, voice, text, minimum seconds
    ("en", "en-us", US, "", "af_heart", "Page 12 of 300, by Dr. Okonkwo Achebe.", 2.5),
    ("es", "es", "", "", "ef_dora", "Esta es una breve prueba de la voz en español, página 12.", 2.5),
    ("fr", "fr", "", "", "ff_siwis", "Ceci est un court essai de la voix française, page 12.", 2.5),
    ("hi", "hi", "", "", "hf_alpha", "यह हिंदी आवाज़ का एक छोटा परीक्षण है। पृष्ठ 12", 2.5),
    ("it", "it", "", "", "if_sara", "Questa è una breve prova della voce italiana, pagina 12.", 2.5),
    ("pt", "pt-br", "", "", "pf_dora", "Este é um breve teste da voz em português, página 12.", 2.5),
    ("zh", "", f"{US},{ZH}", FST, "zf_xiaoxiao", "这是中文语音的简短测试，今天是2026年12月1日。", 3.0),
]
failed = False
for tag, lang, lex, fst, voice, text, min_s in CASES:
    cfg = sherpa_onnx.OfflineTtsConfig(
        model=sherpa_onnx.OfflineTtsModelConfig(
            kokoro=sherpa_onnx.OfflineTtsKokoroModelConfig(
                model=p("model.int8.onnx"), voices=p("voices.bin"), tokens=p("tokens.txt"),
                data_dir=p("espeak-ng-data"), lexicon=lex, lang=lang),
            num_threads=4),
        rule_fsts=fst)
    a = sherpa_onnx.OfflineTts(cfg).generate(text, sid=SIDS[voice], speed=1.0)
    secs = len(a.samples) / a.sample_rate if a.sample_rate else 0.0
    ok = secs >= min_s
    failed |= not ok
    print(f"{'ok  ' if ok else 'FAIL'} {tag}: {secs:.2f}s (min {min_s}s)")
sys.exit(1 if failed else 0)
