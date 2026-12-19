# macOS 補助ツールの作業ルール

## 蓄積した知見

- `macos/bitwig-plugin-window.swift` は、Bitwig Plug-in Host が所有する浮動ウィンドウの確認・操作に使う。画面収録・アクセシビリティ権限を確認し、ウィンドウ ID と位置は毎回取得する。NeuralNote の音声読み込み、採譜、MIDI 書き出しは検証済み。自動ドラッグでは配置を確認できなかったため、アレンジャーへの配置は MCP の直接挿入を利用する。
