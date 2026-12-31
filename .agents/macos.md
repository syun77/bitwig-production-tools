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

- SampleAuditionBatch の各行は position（1始まり）、absolute_path、source_stamp、source_start_s、truncated を含む。Companion の Segment はこれらと duration_seconds、kind、bpm、key を読む。source_stamp はファイルサイズと UTC の更新時刻を / で連結した値。macOS の stat のナノ秒まで比較する。SampleIndex は一覧に source_stamp がある場合に原音と照合する。

- Companion の波形から NSDraggingItem に原音の NSURL を渡し、操作を copy に限定して Bitwig アレンジャーへドロップできる。合成 WAV の配置後に arrangement_get_audio_clips の source_path を確認。試聴 WAV と原音を区別する。

- Companion を manifest.json 指定で起動すると AppDelegate の open が起動完了より前に呼ばれる場合がある。一覧が読み込み済みなら起動時の復元を省き、適用状態の非同期照合が破棄されるのを防ぐ。行背景の波形は表示だけ各行のピークで正規化する。

- Companion の DragGesture は onChanged と onEnded で同じ差分計算を使い、最後の移動も取り込む。実画面で左ドラッグを4方向へ各20 pt送ると、音量は各10%ずつ変化する。

- Companion の自動スクロールはテスト用 NSPanel に NSHostingView を載せ、配下の NSScrollView.contentView.bounds.minY を短い間隔で取得すると移動経過を確認できる。Review.select の audition: false で試聴せず検証可能。

- 一時評価データと非アクティブな NSPanel に載せた NSHostingView の cacheDisplay を使うと、評価更新から約85 ms後の星とリングの発光と、さらに600 ms後の通常表示を比較できる。

- Companion の「評価」は @AppStorage("ShowPresetRatings") で未設定時 ON。全件見送り時は Review.current が nil になるため、一覧種別は items.first から判定する。PanelTests.testPresetRatingVisibility で設定復元と表示サイズを検証する。

- Bitwig の CoreMIDI 初期化失敗は ~/Library/Logs/Bitwig/engine.log の Initializing CoreMIDI client と continuing without it を起点に、macOS の log show で com.apple.coremidi と MIDIServer を同時刻で比較する。ioreg の USB 認識、別プロセスの MIDIClientCreate と入出力列挙、Bitwig 内の接続成否は別々に確認する。

- SV2 のスクリプトメニューとサブメニューはホストの別ウィンドウ（menu）。親を前面化してメニューを開き、以後は再アクティブ化を省いた一時版で各 ID を取得してクリックできた。画面倍率はキャプチャとウィンドウの寸法から照合する。

- Companion の比較画面は @4 接続後、MCPSession で arrangement_selected_note_clips を取得する。実機の同名2件で模擬ノブ・ボタン送信、表示の切替と A/B 交換、差分移動を確認。Swift の AppKit テストが制限環境で signal 6 のときは通常の macOS 環境で ./swift-local test を再実行する。

- 比較詳細のホイールは NSView.scrollWheel で受け、精密入力の蓄積・同方向の90ms制限・慣性除外を適用。実画面で1ページ相当の上下入力が×1→×2→×1になった。比較用 @5 の位置だけは MIDI 値範囲を超えるので Wire.command で別途範囲を検証する。

- 比較パネルは project_snapshot の global_scale.root_note と scale_type を使う。Bitwig 6.2 Beta 3 標準23スケールと CompareScale の音程を照合済み。コントローラー接続中も snapshot を750ms間隔で読み、未知のスケールでは黒鍵の背景に戻す。

- Companion の MIDI 比較はクリップ単体から2トラックへ切り替えて戻る操作を実画面確認。トラックモードは scope=tracks を照合し、トラックごとにクリップの相対拍に開始拍を加えた後、曲頭基準の共通時間軸で比較する。

- Companion の CompareModel は整列後の全行からコードを再計算する。A/B や差分表示で絞り込む前のノートを使う。CompareChordTests で編集と整列方式の変更を検証できる。

- CompareModel.pollSelection は現在のモードで選択を追跡する。クリップ固定時だけ refreshed で元の対象を再照合する。color_rgb は黒の 0 と透明の未設定を区別し、透明ならトラック色を使う。

- CompareModel は初回取得、固定解除、再試行に同じ選択監視を使う。stale 中だけ再取得ボタンを出し、固定を保ったまま再試行する。同じ選択を再取得した場合もエラーを解消する。

- CompareScale の等価判定にはルート音のピッチクラスも含める。C Major と A Minor は構成音が同じでも強調行が異なるため、CompareScaleTests で複数オクターブを確認する。

- DENS8 v0.6 の検証中に画面操作ツールで timeoutReached (-10005) が出ても、Bitwig MCP の project_snapshot と plugin_parameters は応答した。Bitwig 本体のデバイス欄でエディターの表示状態を確認し、bitwig-plugin-window.swift の list で DENS8 / DENS8 の存在を確認してから ARM64-NEON ホストを再取得すると操作できた。専用ツールの screenCapture と accessibility は別権限。前者だけの場合は画面確認に限り、クリックとドラッグは接続済みの画面操作ツールを使用した。
