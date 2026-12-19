# NeuralNote CLI の作業ルール

ボーカルを採譜して Bitwig に配置する作業は、[ボーカルトラックの MIDI 化](vocal-to-midi.md) の手順に従う。

## 実装と検証

- `neuralnote-cli/` を CMake のソースルートとする。ビルドと使い方は [NeuralNote CLI の README](../neuralnote-cli/README.md)、仕様は [設計書](../neuralnote-cli/docs/design.md) を参照する。ローカル検証用の WAV と MIDI は `neuralnote-cli/test/` に置ける。
- NeuralNote CLI は開発中のため、保守性や一貫性が向上する場合は互換性を破る変更も行う。変更の影響範囲を確認し、呼び出し元、テスト、設定、文書、使用例を新しい仕様に揃える。
- コードコメントには現行の動作、設計意図、制約のうち理解に必要な内容を残す。実装後は重複、不要な処理や互換コード、命名、構造を見直してから、関連する検証を再実行し、結果を進捗に記録する。

## 蓄積した知見

- NeuralNote v2.2.1 の推論基盤は `DamRsn/muscriptor.cpp` の `6edb16425d1d6b4c2a13f062659777066a2424c9`。入力は 16 kHz モノラル float32、出力は楽器別のノートイベント。エンジン既定の 200 ms 先頭パディング、無音処理、時刻補正を使う。
- 採譜対象は `TranscribeOptions::instruments` に渡す。ボーカルには上流の Voice グループを指定する。GGUF 重みにはコードと別の配布条件があるため、モデルカードと NOTICE を確認する。
