# DENS8 v0.7 マクロ

**MENU → DENS8 / ANALOG LAB → MACROS** で開く。Compact では **Routing** を押すか、M1〜M4 のラベルをクリックする。ラベル下のバーでノブ位置を変更できる。プリセット候補を選択中なら Cancel で現在の音色に戻す。マクロ導入前の音色は4つのノブがすべて0%で、割り当ては空の状態で開く。

## LAB から割り当てる

CURRENT で M1〜M4 を下線付きの数値にドラッグする。初期値は +25%、Shift を押して離すと −25%。深さを調整して **Assign** で確定する。**Cancel edit** または Esc で取り消せる。既存の対象にドロップすると元の深さが開き、**Update** で同じ行を変更できる。空きがない場合は MACROS で不要な行を Clear する。深さ0での確定は無効。

例として M1 を Cutoff に +40% で割り当て、M1 をクリックしてノブを50%にする。BACK TO LAB で戻ると、他の割り当てがなければ NOW が BASE より正規化値で0.20高くなる（上限1）。

## 行ごとの編集

**Add starter routes** で次の割り当てを空き行に追加する。既存の割り当てやノブ位置は保持する。

| Bitwigのオートメーション名 | 対象 | 深さ |
|---|---|---:|
| DENS8 M1 Brightness | Filter Cutoff | +40% |
| DENS8 M2 Detune | Osc 2 Detune | +25% |
| DENS8 M3 Attack | Amp Env Attack | +30% |
| DENS8 M4 Tail | Amp Env Release | +35% |

**Edit M1〜M4** でノブを選び、各8行に対象を指定する。対象は上の4項目に Filter Resonance、Filter Env Amount、Filter Env の ADSR、Amp Env の Decay と Sustain、EDGE を加えた13項目。深さは −100〜+100%。Clear または深さ0でその行を解除する。Zero knobs は割り当てを保ったまま4ノブを0に戻す。Bitwig のオートメーションが有効な場合は再生位置の値が優先される。

- BASE は音色の基準値。RANGE はノブ全体の可動範囲。NOW は4ノブを合算した目標値で、20 ms の平滑化とボイスごとの変調を適用する前の値。
- 例として Brightness 50% × 深さ +40% は、Cutoff の正規化値に 0.20 を加算する。複数ノブの増減を合計した後、0〜1に制限する。同じノブの中で同じ対象の重複はできない。
- A/B 試聴もマクロを反映する。A は比較対象に応じて合成後の Filter Env Amount または EDGE をゼロにする。BACK TO LAB で戻り、EXPERT から通常の音色保存を行える。

## 保存と互換性

DAW 状態と FXP に Dens8Macros 版2を保存する。版1のノブと割り当てを維持し、EDGE は0%で開く。マクロ情報のない旧音色と未知の版は未割り当てで開く。版2の音色を旧版で開くとマクロが読めないため注意。既存の12対象の番号を維持し、EDGE を末尾に追加した。VoiceMatrix の8行は引き続きすべて使える。

## 検証

DENS8 のディレクトリで `./build.sh` を実行する。画面付きの追加試験は次で実行できる。

```sh
DENS8_DOCUMENT_FOLDER="$PWD/ignore/dens8/test-data" \
DENS8_MACRO_SNAPSHOT="$PWD/ignore/dens8/macro05.png" \
ignore/dens8/src/tests/obxf-tests_artefacts/Release/obxf-tests '[macro]'
```

Bitwig では空の検証プロジェクトで推奨経路を追加し、0拍目をすべて0%、2拍目を順に20%、40%、60%、80%として直線補間する。再生中に4ノブが追従し、既存104項目が変化しないことを確認する。先頭に戻して全公開値を比較する。確認後は検証プロジェクトを保存せず閉じる。
