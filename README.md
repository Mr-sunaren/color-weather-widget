# シンプルな天気ウィジェットアプリ（カラーウェザー） / Simple Weather Widget

色と図形だけで天気を表現する、シンプルな Android 用ウィジェットアプリです。  
A minimalist Android weather widget app that displays forecasts using only colors and customizable shapes.

## スクリーンショット / Screenshots

| テーマ1 | テーマ2 |
| :---: | :---: |
| <img src="https://github.com/user-attachments/assets/b3f21f5d-2e2e-47b1-98b1-560548cee525" width="240"> | <img src="https://github.com/user-attachments/assets/b3920a89-1637-48ac-b494-82bd96c2ed8c" width="240"> |
| **テーマ3** | **テーマ4** |
| <img src="https://github.com/user-attachments/assets/2d16935a-d97d-4fa9-9b8b-78f7d6a2fd10" width="240"> | <img src="https://github.com/user-attachments/assets/643550e2-b0f0-430b-8c26-973dd48cefbc" width="240"> |

## 主な特徴 / Features

- **文字や天気アイコンなし（色と形のみ）**  
  晴れ・曇り・雨・雪・台風などの天気を、好みの色と図形でミニマルに表示します。
- **2色分割・曜日ドット**  
  天気の変わり目を2色分割で表現し、週末などはドットでひと目で分かります。
- **豊富な図形とカスタム形状**  
  丸・角丸四角・四角・三角・ひし形・六角形・星型・猫の顔・x型（クロス）・花・ハート・スペードなどに加え、<b>手描き（カスタム）</b>の図形も作成できます。
- **3種類のウィジェット・自由な配色**  
  配置する場所に合わせて3タイプから選べ、テーマや天気ごとの色も調整できます。
- **地域検索と予報表**  
  アプリ内から地域を検索して設定でき、予報表でまとめて天気を確認できます。

## インストール方法 / Installation

- **対応環境:** Android 8.0 以上

1. [Releases ページ](https://github.com/Mr-sunaren/color-weather-widget/releases) を開きます。
2. 最新リリースの **Assets** から **`app-release.apk`** をダウンロードします。
3. ダウンロードした APK ファイルを開き、画面の案内に従ってインストールします。  
   （※ Google Play ストア外からのインストールになるため、必要に応じて「不明なアプリのインストール」を許可してください）
4. ホーム画面を長押しして「ウィジェット」から **カラーウェザー** を追加します。

## 通信先・プライバシー / Network & Privacy

- 位置情報の取得に GPS 権限は使用しません。
- 天気データと位置情報の取得のため、以下の外部 API と通信します。
  - **Open-Meteo API**（天気予報データ）
  - **国土地理院 API**（地域情報）

## クレジット / Credits

- Weather data by [Open-Meteo.com](https://open-meteo.com/)
- 地理情報データ：国土地理院

## ライセンス / License

このプロジェクトは [MIT License](LICENSE) の下で公開されています。  
Copyright (c) 2026 Mr-sunaren
