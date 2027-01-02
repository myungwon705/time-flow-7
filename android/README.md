# 타이모 안드로이드 앱 (APK) + 홈 화면 위젯

`https://myungwon705.github.io/time-flow-7/` 웹앱을 WebView로 감싼 안드로이드 앱과 **진짜 홈 화면 위젯 2종**입니다.
웹앱 파일(`index.html`, `widget.html`, `sw.js`)은 전혀 수정하지 않고, 앱이 페이지에 스크립트를 주입해 `localStorage`를 읽어 위젯에 동기화합니다.

## 위젯

| 이름 | 크기 | 내용 |
| --- | --- | --- |
| 타이모 (2×2) | 2×2 정사각 | 말랑콩 아이콘 · `N/7` · 지금/다음 타임블록(남은 시간·제목) · 오늘의 핵심 할 일 1줄 |
| 타이모 (4×1) | 4×1 가로 띠 | 말랑콩 아이콘 · 지금/다음 타임블록(시간·제목) · `N/7` · `+` 버튼(빠른 추가로 앱 열기) |

- 위젯을 탭하면 타이모 앱이 열립니다.
- 4×1 위젯의 `+`를 누르면 수집함 입력칸으로 바로 이동합니다.
- 위젯은 30분마다(`updatePeriodMillis`) + 앱이 데이터를 저장할 때 + 시간/날짜/시간대 변경 시 다시 그려지며,
  저장된 주간 타임블록으로부터 현재 시각 기준 "지금/다음" 블록을 다시 계산합니다.
- 라이트/다크 모드를 자동으로 따릅니다(`values/`, `values-night/`).

## 데이터 연동

1. 앱이 페이지 로드 후 `window.__taimoSync`를 주입합니다.
2. 이 함수가 `tf7_task_*` · `tf7_block_*` · `tf7_p_<날짜>_<1..7>` 저장값에서 오늘의 핵심 할 일(최대 3개), 미완료 타임블록, 원칙 달성 수 `N/7`을 뽑아 JSON 스냅샷을 만듭니다.
3. `TaimoWidgetBridge.syncSnapshot(json)` → `SharedPreferences("taimo_widget")`에 저장 → 두 위젯 즉시 갱신.
4. 앱이 화면에 있는 동안 15초마다, 그리고 앱을 벗어날 때(`onPause`) 동기화합니다.

> 안드로이드 WebView의 저장소는 삼성 브라우저의 저장소와 별개입니다. 앱 저장소가 비어 있으면 화면 아래에
> "브라우저에서 쓰던 타이모 데이터 가져오기" 배너가 뜨고, 수집함 맨 아래 **내 데이터 백업(JSON 저장)** 파일을 골라 넣으면 됩니다.

## 앱 안에서의 웹앱 동작

- `blob:` 다운로드(`.ics` 저장, 백업 JSON 저장)는 주입 스크립트가 가로채 안드로이드 **다운로드/타이모** 폴더에 저장합니다.
- `window.open`·`target=_blank`·외부 링크(`tmap://`, `https://map.kakao.com`, 구글 캘린더 등)는 기기 기본 앱/브라우저로 엽니다.
- WebView에서는 음성 인식(`webkitSpeechRecognition`)이 지원되지 않아 마이크 입력은 동작하지 않을 수 있습니다(삼성 브라우저에서는 그대로 사용 가능).

## 빌드

- 결과물: GitHub Release `taimo-apk-latest` 의 `taimo-widget-latest.apk`
  (https://github.com/myungwon705/time-flow-7/releases/latest/download/taimo-widget-latest.apk)
- 로컬: JDK 17 + Android SDK(platform 35) 에서 `cd android && gradle assembleDebug`

### GitHub Actions 자동 빌드 워크플로

워크플로 정의는 `android/github-workflows/build-android-apk.yml` 에 있습니다.
Pickle의 GitHub App 토큰에는 `workflows` 권한이 없어 `.github/workflows/` 로 직접 푸시할 수 없기 때문입니다.
GitHub 웹에서 `.github/workflows/build-android-apk.yml` 파일을 만들어 이 내용을 붙여넣으면
`android/**` 를 고칠 때마다 APK가 자동 빌드되어 Release `taimo-apk-latest` 가 갱신됩니다(수동 실행: Actions → Build Taimo Android APK → Run workflow).

## 서명

`app/taimo-signing.p12` 는 공개 저장소에 포함된 **디버그용 고정 서명 키**입니다(비밀 정보 아님).
같은 키로 계속 서명해야 앱을 업데이트해도 기존 데이터(로컬 저장소·위젯 설정)가 유지됩니다.
