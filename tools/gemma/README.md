# Gemma 4 E2B for the radio

Радио Акежана is led by Gemma 4 E2B of Google when the listener turns it on (Radio → Settings → Gemma 4 E2B). It is loaded once and runs on the phone with [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM).

The file of Google (`litert-community/gemma-4-E2B-it-litert-lm`, 2482 MB) can also see and hear and knows 262144 words in 140 languages. The radio needs none of that:

    words.py tokenizer.model kept.npy <folder with ru.parquet, en.parquet, …>
    small.py gemma-4-E2B-it.litertlm kept.npy gemma-4-E2B-akehook.litertlm <folder for the parts>

leave out sight and hearing and keep the 49280 words of Russian, English, Ukrainian, Kazakh, German and Polish. No weight that is left was changed. The result has 994 MB, SHA-256 `8bb873850c5e753c278719412e9b3e3ea4a9e873056a48937cb27ad8d865dd14`.

It cannot become much smaller than this without another model: the layers alone have 700 MB at 2 to 4 bits a weight.

`service/Gemma.kt` loads the small file from https://huggingface.co/Tyare/akehook-gemma-4-e2b and takes the one of Google when that is gone. Beside it the engine writes 703 MB once; with them the app needs about 200 MB of its own memory while Gemma works, without them it were 2.2 GB (measured on a computer).
