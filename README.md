# 카카오 알림 팝업 (KakaoNotiPopup)

갤럭시 S23 Ultra (삼성 One UI) 환경에서 **PC 카카오톡 사용 중** 모바일 알림창에만 조용히 쌓이고 상단 팝업·알림음이 울리지 않는 문제를 해결하는 경량 Android(Kotlin) 네이티브 앱입니다.

## 주요 특징
- **실시간 카카오톡 알림 감지**: `NotificationListenerService`로 `com.kakao.talk` 알림만 실시간 감지
- **허용 채팅방 필터 + 자동 학습**:
  - 카카오톡 `알림센터에 메시지 표시 = 모든 채팅방` 설정을 유지한 채, 알림 꺼둔 채팅방은 알림센터에만 조용히 두고 팝업에서 제외
  - 모바일 단독 사용 시 기본 알림이 정상 울린(알림 켠) 채팅방은 자동으로 허용 목록에 학습
  - 앱 UI에서 최근 감지된 채팅방을 원탭으로 허용하거나 직접 추가/제외 가능
- **Heads-up 팝업 재생성**: `IMPORTANCE_HIGH` 4채널 구조(알림음+진동 / 알림음 / 진동 / 무음 팝업)로 앱 내 토글이 Android 8+에서도 즉시 반영
- **원본 채팅방 바로 이동**: 카카오톡 원본 알림의 `PendingIntent`를 그대로 연결해 팝업 터치 시 해당 채팅방으로 즉시 이동
- **중복 알림 최소화**:
  - 모바일 단독 사용 중 카카오톡 자체가 이미 `IMPORTANCE_HIGH` 소리/진동 팝업을 울릴 때는 자동 스킵
  - PC 카톡 사용 중 무음 채널 / `setSilent(true)` / `FLAG_ONLY_ALERT_ONCE`로 내려오는 알림만 강제 팝업
  - SHA-256 해시 지문 기반 메모리 캐시로 프로필 이미지 갱신 등 연속 재발행 차단
  - PC에서 읽거나 원본 알림이 삭제되면 재생성 알림도 자동 정리
- **시스템 알림 제외**: 그룹 요약, 진행률 바(파일 전송/백업), 포그라운드/고정 알림, 보이스톡/페이스톡, PC 로그인 알림 등 비메시지 알림 제외
- **보안 & 프라이버시**: `INTERNET` 권한 미선언, 루팅 불필요, 외부 서버 없음, 메시지 내용 영구 저장 없음(`allowBackup=false`)
- **지속 동작 (One UI 최적화)**: 재부팅/업데이트 후 `BootReceiver` + `requestRebind()` 자동 복구 및 배터리 최적화 제외 원탭 안내

## 필요한 권한
| 권한 | 용도 | 비고 |
| --- | --- | --- |
| `BIND_NOTIFICATION_LISTENER_SERVICE` | 카카오톡 알림 실시간 감지 | 필수 (시스템 설정에서 허용) |
| `POST_NOTIFICATIONS` | Android 13+ 상단 팝업 알림 표시 | 필수 (런타임 허용) |
| `VIBRATE` | 팝업 알림 진동 | 자동 허용 |
| `RECEIVE_BOOT_COMPLETED` | 재부팅 후 서비스 자동 재바인딩 | 자동 허용 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 삼성 One UI 절전/초절전 종료 방지 | 권장 |

## 갤럭시 S23 Ultra 초기 설정 방법
1. APK 설치 후 앱 실행
2. *(APK 직접 설치 시)* 알림 접근 권한 스위치가 회색으로 막혀 있다면:
   - **설정 → 앱 → 카카오 알림 팝업 → 우측 상단 ⋮ → 제한된 설정 허용**
3. 앱 화면에서 **알림 접근 권한**, **알림 표시 권한**, **배터리 최적화 제외(제한 없음)** 허용
4. **테스트 알림 보내기** 버튼으로 상단 팝업과 소리·진동 확인

## 로컬 APK 빌드 방법 (Android Studio / Gradle)
1. Android Studio에서 이 프로젝트 폴더(`kakaoNotiApp`)를 엽니다.
2. Gradle Sync 완료 후 상단 메뉴 **Build → Build Bundle(s) / APK(s) → Build APK(s)** 클릭
   - 또는 터미널에서 `gradle assembleRelease` (또는 Android Studio 터미널에서 `./gradlew assembleRelease`) 실행
3. 생성된 APK 경로: `app/build/outputs/apk/release/app-release.apk`

## GitHub Release 자동 APK 배포
`.github/workflows/release-apk.yml` 워크플로가 포함되어 있습니다.
- `v1.0.0` 형태의 태그를 push하면 GitHub Actions가 자동으로 단위 테스트 실행 → APK 빌드 → GitHub Release에 APK 첨부 배포까지 수행합니다.
- 선택 사항: 추후 버전 업데이트 시 재설치 없이 덮어쓰려면 GitHub Repository Secrets에 `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`를 등록하면 됩니다.
