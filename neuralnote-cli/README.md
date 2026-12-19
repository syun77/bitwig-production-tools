# NeuralNote CLI

NeuralNote v2 と同じ MuScriptor 推論基盤で、ローカルの音声を MIDI に変換します。現在は、採譜対象を1楽器に指定して Standard MIDI File を1本出力できます。

## ビルド

Apple Silicon の macOS で Xcode の C++ コンパイラと Homebrew を使用します。初回の CMake 設定では固定した推論ライブラリとビルド依存を取得します。以下のコマンドは bitwig-production-tools のルートから実行します。

```bash
cd neuralnote-cli
brew install cmake pkgconf libsndfile ffmpeg
cmake -S . -B build -DCMAKE_BUILD_TYPE=Release
cmake --build build --parallel
```

## ボーカルを MIDI に変換

採譜する WAV のパスを指定します。この例では 143 BPM のボーカルを変換します。

```bash
./build/neuralnote transcribe "/path/to/vocals.wav" \
  --bpm 143 --instrument voice --output "./vocal.mid"
```

既定のモデルは NeuralNote v2 が保存した `~/Library/NeuralNote/models/muscriptor-medium-f16.gguf`（Medium）です。別の場所に置いた同モデルは `--model PATH` で指定できます。楽器名は `./build/neuralnote instruments` で確認できます。

出力先の親フォルダを用意し、新規の `.mid` ファイルを指定してください。成功時は stdout の JSON に `midi_path`、`note_count`、実際の `device` を返します。ノートが見つからなければ `status: "no_notes"` を返します。

生成した MIDI は [Bitwig MCP](../bitwig-mcp/) の `arrangement_import_midi_notes` に渡せます。元の音声と同じタイミングに置く場合は Bitwig 側の固定 BPM を変換時の BPM と一致させます。楽器別ディレクトリ出力など、後続の機能は [仕様・設計書](docs/design.md) を参照してください。
