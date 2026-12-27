# MIDI コピーの開発ガイド

- `midi-copy/` をテストの実行起点とする。テストでは Python の標準ライブラリのみを使う。実機確認は [手動検証手順](../midi-copy/docs/manual-test.md) に従う。
- 仕様変更時は、Bitwig の送信側、macOS ブリッジ、Synthesizer V の受信側、テスト、文書を揃える。既存仕様との互換性は要件に含めない。変更後は重複や不要な処理を見直し、関連する検証を再実行する。

## Verified development environment and API constraints

- The locally installed Bitwig Studio 6.0.11 Controller API documentation is at `/Applications/Bitwig Studio.app/Contents/Resources/Documentation/control-surface/api/`.
- Bitwig Controller extensions can follow the selected Arranger clip with `createArrangerCursorClip(...)` and inspect notes through the finite step grid (`NoteStep`), but the API does not expose a way to register an extension-defined command in Bitwig's keyboard-shortcut list.
- The Controller API does not expose an Arranger clip's absolute timeline position through `Clip`/`CursorClip`; do not claim that absolute-position transfer is available without a separate, verified source for that position.
- Synthesizer V Studio 2's script runtime is ECMAScript 5.1. Keep delivered Synthesizer V scripts ES5-compatible.
- Synthesizer V scripts can read selected piano-roll notes with `SV.getMainEditor().getSelection().getSelectedNotes()`, read lyrics with `Note.getLyrics()`, and write text to the OS clipboard with `SV.setHostClipboard(...)`.
- Run the repository's automated checks with `python3 -m unittest discover -s tests -v`; use JXA only as a local syntax parser for JavaScript because host API behavior still requires manual testing in Bitwig and Synthesizer V.

## VOCALOID integration constraints

- Yamaha's [VOCALOID6 FAQ](https://www.vocaloid.com/en/support/faq/614) confirms that custom Job Plug-ins are unsupported. VOCALOID6.4 and later provide a built-in [Extract Lyrics command](https://www.vocaloid.com/learn/ln6213/) for selected notes in the Musical Editor. For Bitwig-to-VOCALOID6 note transfer, SMF import is a documented entry point. The Synthesizer V clipboard JSON has no documented VOCALOID6 consumer.

## ARA integration constraints

- [Bitwig Studio 6.2 ARA 2](https://www.bitwig.com/whats-new/#advanced-editing-with-ara-2) applies ARA plug-ins to Arranger audio clips. The documented integration does not expose the selected Arranger note clip for direct transfer to Synthesizer V Studio 2 Pro. [Dreamtonics documents](https://sv2.docs.dreamtonics.com/en/audio-setup) ARA Bridge Mode for host synchronization and Full ARA Mode for audio-clip integration.

## Bitwig 6.2 Controller API constraints

- [Bitwig 6.2 Beta 1 Controller API 26](https://downloads.bitwig.com/6.2%20Beta%201/Release-Notes-6.2-Beta-1.html#controller-api-additions) adds `NoteStep.offset()` for recovering note timing relative to the grid. API 26 assigns notes to the nearest step, so validate same-pitch notes sharing a step and notes near scan-window boundaries before increasing the step size.
- The 6.2 Beta 1 Controller API additions do not list an OS clipboard writer for arbitrary text. The MIDI-copy script hands JSON to the macOS bridge, which writes it with `/usr/bin/pbcopy`.

## Synthesizer V 2 の歌詞入力

- MCP の MidiCopy.Note に歌詞欄はなく、PasteBitwigMidi.js は新規ノートに setLyrics("la") を設定し、最後にグループを選択する。[標準の歌詞一括入力](https://sv2.docs.dreamtonics.com/ja/enter-notes)はグループ内の対象ノートを選択して右クリックする。

## SV2 の外部連携

- [公式スクリプト仕様](https://resource.dreamtonics.com/scripting/) は JS ES5.1 と Lua 5.4、SV.setTimeout による待機に対応。[SV2 の Lua ファイル通信例](https://qiita.com/claudecat/items/9212b7b2dfb4c8afce09)は Windows。macOS VST3 の待機・読み書きは実機確認が必要。MidiCopy の startBeat はクリップ内部の再生開始位置であり、配置拍は別途照合する。
