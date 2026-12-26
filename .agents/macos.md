# macOS 補助ツールの作業ルール

## 蓄積した知見

- `macos/bitwig-plugin-window.swift` は、Bitwig Plug-in Host が所有する浮動ウィンドウの確認・操作に使う。画面収録・アクセシビリティ権限を確認し、ウィンドウ ID と位置は毎回取得する。NeuralNote の音声読み込み、採譜、MIDI 書き出しは検証済み。自動ドラッグでは配置を確認できなかったため、アレンジャーへの配置は MCP の直接挿入を利用する。

- X-TOUCH MINI Companion は SwiftPM のキャッシュを .build に指定する ./swift-local を使用する。Core Audio の初期化とリリースの dSYM 生成は制限環境で失敗し、通常の Mac 環境で ./swift-local test と ./build.sh が成功した。アプリ起動時のループバック往復確認は実機未接続で python3 Tests/loopback.py を使う。
- Companion のタイトルバーはボタンを除く全幅の背景 NSView で移動する。ドラッグ終了時に ReviewPanelOrigin にグローバル座標を保存。defaults read io.github.bitwig-production-tools.xtouchcompanion ReviewPanelOrigin と再起動後のウィンドウ座標を比較する。AppKit は左下、CGWindow は左上が基準で、画面画像のピクセル移動量は表示倍率で割る。
- Companion は preset-index.sqlite3 を読み取り専用で開き、プリセット ID と試聴条件を照合して既存の /audition を WKWebView に表示する。実パネルで確認画面とキャンセルを確認。確定は60秒以内で、星や採否とは独立。
- Companion の共通評価は ratings.json 保存後に sync-state.json との差分を preset_rate へ送る。星を省略すると旧値が残るため、星だけを取り消す場合は clear 後に採否と理由を再送する。隔離したMCPで同一評価の重複防止と clear を確認済み。実MCPでは PresetFeedback.sync の call を history に限定して既存11件の一致を確認。

- Companion の行別 INSERT は project_snapshot、preset_search、preset_load の dry_run で対象と試聴版を照合する。8件の実機照会で manifest の revision は preset_search の render_revision と一致。requested は要求受付なので device_chain_list の device_index と保存版名で反映を確認し、再試行は読み取りだけにする。

- Companion の VoiceProbe はプリセットごとに別プロセスで起動する。終了ステータス14は時間切れで、発音判定から再取得可能。Xpand!2 は Cont の復元が必要。M1 2.4.1 と ZENOLOGY 2.0.9 の保存形式は Tools/StoredVoices.h を参照し、形式が異なる場合は判定を保留する。

- Companion のコード自動対応は UserDefaults の AutoChord（未設定時 ON）を INSERT 開始時に取得する。見送り行のグレー化は表示のみで操作は有効。実画面でスイッチの往復と見送り・保留の表示差を確認した。

- Panel の INSERT 処理中の外観は Review の sendPreset に遅延を注入し、NSHostingView の cacheDisplay で確認できる。オフスクリーンでは grayscale 単独だとアクセントが残るため、処理中は色も直接グレーに指定する。

- Companion は preset_voicings の ID・解析版・ファイルサイズ・更新時刻(ns)を照合する。パネルの自動取得は試聴版が一致するキャッシュから優先し、発音判定ボタンは再解析する。Tools/index-voices.py は再実行で未処理分を再開可能。Avenger の未使用 PITCH は別の音色の値が残るため毎回インスタンスを作り直す。実音源13件で単独読み込みと全パラメーターが一致した。
