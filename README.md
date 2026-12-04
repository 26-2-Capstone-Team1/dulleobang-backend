# 둘러방 백엔드

Java 21, Spring Boot, PostgreSQL 기반 API입니다. AI 작업 처리는 [AI 워커](ai_worker/README.md)를 실행합니다.

## API와 브랜치

공개 API는 `/api`를 사용합니다. 요청과 응답은 [OpenAPI 계약](src/main/resources/contract/mobile-openapi.json)을 기준으로 합니다. GPU 워커는 `/api/v1/internal/ai-jobs`를 사용합니다.

| 기존 공개 호출 | 새 호출 |
|---|---|
| `/api/v1/listings` 및 하위 경로 | `/api/listings` 및 하위 경로. 매물 등록·수정 금액은 만원 단위입니다. |
| `POST /api/v1/listings/{id}/captures/zip` | `POST /api/listings/{id}/captures`에 ZIP을 전달합니다. |
| 캡처 업로드 세션 제출 | `POST /api/listings/{id}/captures` 또는 `POST /api/furniture/{id}/captures`에 JSON으로 `uploadSessionId`를 전달합니다. |
| `/api/v1/chats` 및 하위 경로 | `/api/chat` 및 하위 경로를 사용합니다. 메시지는 `POST /api/chat/{id}`에 `message`로 전달합니다. |
| `/api/v1/users/me/listing-agent-verification` | `/api/users/me/agent-profile`에 multipart 문서 또는 JSON의 `documentFileId`로 신청합니다. |
| `PUT /api/v1/listings/{id}/scrap` | `POST /api/listings/{id}/scrap` |
| SAM 3D 스튜디오 가져오기 | 백엔드 브리지가 `POST /api/furniture/sam3d-imports`를 호출합니다. |

기존 외부 호출자는 새 경로와 응답 형식에 맞춰 이전합니다. 기존 v1 OpenAPI 파일은 내부 스키마 및 요청 검증의 참조로 사용합니다.

`main`은 릴리스, `develop`은 통합 브랜치입니다. 새 기능은 `develop`에서 작업 브랜치를 만들어 통합합니다. 자세한 결정은 [앱 매물 API](docs/adr/0001-app-listing-contract.md), [PostgreSQL 데이터 접근](docs/adr/0002-postgresql-access.md), [Git Flow](docs/adr/0003-git-flow.md), [Spring Boot 전환](docs/adr/0004-spring-boot-migration.md)에 있습니다.

## Windows 로컬 실행

JDK 21과 Docker Compose를 준비한 뒤 저장소 루트에서 실행합니다.

```powershell
docker compose up -d --wait postgres
powershell -ExecutionPolicy Bypass -File .\scripts\run.ps1
```

기본 주소는 `http://localhost:8081`입니다. 실행 스크립트는 개발용 서명 키를 `.runtime/dev-secrets.json`에 생성합니다. DB를 직접 준비한 경우 환경변수 `DB_URL`, `DB_USER`, `DB_PASSWORD`를 지정합니다.

## 빌드와 배포

```bash
./gradlew bootJar --no-daemon
```

Windows에서는 `gradlew.bat bootJar --no-daemon`을 실행합니다. 생성된 JAR는 `build/libs/dulleobang-backend-v2-2.0.0-p7.jar`입니다. 직접 실행하려면 환경변수를 설정하고 `java -jar`에 JAR 경로를 전달합니다. Linux VM에 systemd 서비스로 설치하려면 `sudo bash scripts/deploy-vm.sh /path/to/app.jar`를 실행합니다.

| 환경변수 | 설정 |
|---|---|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | PostgreSQL 접속 정보 |
| `JWT_SECRET`, `WORKER_JWT_SECRET`, `STORAGE_SECRET` | 서로 다른 32자 이상의 서명 키 |
| `BASE_URL` | 앱과 워커가 접근하는 서버 주소 |
| `PORT`, `V2_DATA_DIR` | API 포트와 영속 파일 저장 경로 |
| `CORS_ORIGINS` | 웹 클라이언트의 허용 출처 |
| `KAKAO_APP_ID`, `GOOGLE_CLIENT_IDS` | 소셜 로그인 설정 |
| `SAM3D_ENABLED`, `SAM3D_URL` | 온라인 가구 가져오기를 사용할 때 `true`와 SAM3D 서비스 주소 |

`.env.example`의 값을 환경변수로 전달합니다. VM 서비스는 `/etc/dulleobang/backend.env`를 읽습니다. 시작 후 `/health/live`와 `/health/ready`에서 상태를 확인합니다.

## 방 메시 응답

`GET /api/listings/{id}/space`는 기존 `meshUri`로 고해상도 방 GLB를 반환합니다. 파일이 등록된 경우 폰 기본용 `meshMobileUri`와 호환용 `meshFallbackUri`를 추가로 반환합니다. 세 URL은 모두 서명된 GLB URL이며 HTTP 응답의 `Content-Type`은 `model/gltf-binary`입니다.

완료 결과의 `meshSource.roomAsset`에는 기존 방 파일을 넣고, 추가 파일은 `roomMobileAsset`과 `roomFallbackAsset`에 넣습니다. 워커 출력은 두 파일을 `SOURCE_MESH` 역할로 등록하고 각각 `room-mobile`과 `room-fallback` 키를 사용합니다.

방 GLB에만 `KHR_texture_basisu`와 `EXT_meshopt_compression`을 허용합니다. KTX2는 GLB에 내장합니다. 가구와 충돌 GLB에는 기존 압축 규칙을 적용합니다.

방의 시각화 GLB는 기존 이미지당 4천만 화소 한도에 더해 8192×8192 이하 텍스처를 허용합니다. 가구와 충돌 파일의 텍스처 한도는 기존과 같습니다.

> `GET /api/listings/{id}/space` 응답에는 거울이 있는 경우 `mirrors` 배열을 포함합니다. 각 거울의 `center`, `normal`, `u`, `v`는 방 메시와 같은 ARKit Y-up 좌표계의 벡터이고, `width`와 `height`는 미터입니다. 방 결과의 `meshSource.mirrors`를 응답에 사용합니다. 워커는 앱용 `space.json`에 포함된 `mirrors` 또는 거기에 명시된 상대 경로 `mirrorUri`에서 이 값을 읽습니다.

## 매물 핫클립

방 촬영 제출이 성공하면 Spring Boot에서 3D 복원과 별도로 핫클립 작업을 시작합니다. 촬영의 카메라 pose와 LiDAR 깊이·신뢰도를 사용해 샘플링한 픽셀을 월드 좌표로 역투영합니다. 새로 보여 주는 20 cm 공간 셀이 많은 3초 구간부터 최대 3개를 선택합니다. 깊이가 없으면 카메라 위치와 방향의 다양성을 사용합니다. 촬영 프레임 간격이 너무 벌어지거나 3초 구간을 만들 수 없으면 클립 개수가 줄어듭니다.

방 촬영 앱은 실제 카메라 프레임을 시간 순서대로 `capture/hotclip.mp4`에 저장합니다. `capture/meta.json`의 `hotClipVideo`에는 시작·끝 시각, 저장된 프레임 수, FPS가 기록됩니다. 백엔드는 선택된 pose의 시각을 영상 시간으로 변환해 해당 3초를 잘라냅니다. 영상이 없거나 선택한 구간을 포함하지 않는 촬영본에는 기존 JPEG 프레임을 사용합니다.

핫클립은 서버에서 생성하는 1280×720 무음 H.264 MP4입니다. 촬영 ZIP에 기록된 `videoFps`가 60 이상이면 60fps, 그 외에는 30fps로 출력합니다. 영상은 항상 3초이며, 응답의 `fps`는 인코딩에 사용한 실제 값입니다. GPU VM 없이 생성됩니다. 기능을 활성화한 뒤 제출한 방 촬영부터 생성됩니다. 재촬영 제출 후에는 새 클립이 준비될 때까지 갤러리에 매물 사진을 표시합니다.

### 백엔드 실행 설정

Spring Boot 실행 환경에 FFmpeg와 `libx264` 인코더를 준비하고 `HOTCLIP_ENABLED=true`를 설정합니다. 실행 파일이 서비스의 PATH에 없으면 `HOTCLIP_FFMPEG`에 절대 경로를 지정합니다. Flyway V13~V14 마이그레이션은 Spring Boot가 기동하면서 적용합니다. 기존 `BASE_URL`을 운영 HTTPS 주소로 유지합니다.

### iOS 앱 연동 지시문

1. `Endpoints.swift`의 `ListingAPI`에 `GET /api/listings/{listingId}/hot-clips`를 추가해 주세요. `APIClient`에 넘기는 상대 경로는 `listings/{listingId}/hot-clips`입니다. 조회 권한은 매물 상세와 같습니다. 촬영 ZIP 업로드는 기존 `POST /api/listings/{id}/captures`를 사용합니다.
2. `ListingDetailView`의 `PhotoCarousel`을 3D·동영상·사진 페이지를 담는 갤러리로 확장해 주세요. `clips`는 서버 순서 그대로 사용합니다. 화면 구성은 아래 표를 따릅니다. 3D 페이지는 기존 `open3D`로 열고 새로 준비됐을 때도 현재 보고 있는 클립은 유지해 주세요.
3. 상세 로드 및 방 촬영 업로드 후 핫클립 상태를 받아 주세요. 기존 `load()`의 `JobAPI.wait`와 병렬로 조회하면 3D 복원 중에도 클립을 표시할 수 있습니다. `PROCESSING`인 동안 화면이 보이면 5초 간격으로 갱신해 주세요. 클립이 먼저 준비되면 바로 표시하고, 3D가 완성되면 같은 갤러리를 다시 갱신해 주세요. 기존 3D 작업 조회에 실패한 경우 진행 중인 매물에 한해 핫클립 응답의 `spaceReady`를 함께 확인해 주세요. 화면 이탈 시 갱신을 중단해 주세요.
4. `AVPlayer`에 `videoUri`를 그대로 넘겨 주세요. MP4 주소에 API 기본 주소나 Bearer 토큰을 덧붙일 필요는 없으며, 바이트 범위 요청을 지원합니다. 활성 클립만 재생하고 스와이프, 화면 이탈, 앱 백그라운드 전환 시 일시정지해 주세요. `urlExpiresAt`이 지났거나 만료로 재생이 실패하면 목록을 다시 한 번 받아 같은 `clipId`의 주소로 재시도해 주세요.
5. `MockBackend`와 화면 테스트로 클립 준비 전 사진 표시, 3D 복원 중 클립 재생, 복원 뒤 3D 첫 페이지와 뒤쪽 클립 스와이프, 링크 만료 후 재조회, 클립 생성 실패나 구버전 서버의 404에서 사진 표시를 확인해 주세요.

| `spaceReady` | `clips` | 상세 갤러리 순서 |
|---|---|---|
| `false` | 있음 | 핫클립 |
| `true` | 있음 | 3D → 핫클립 |
| `false` | 비어 있음 | 매물 사진 |
| `true` | 비어 있음 | 3D → 매물 사진 |

`status`는 `NOT_AVAILABLE`(아직 결과 없음 또는 쓸 만한 구간 없음), `PROCESSING`, `READY`, `FAILED` 중 하나입니다. `captureId`는 최신 핫클립 작업의 촬영 ID이며 작업이 없으면 `null`입니다. `startOffsetMs`는 원본 촬영 시작 기준이며 클립은 항상 처음부터 재생합니다.

```json
{
  "status": "READY",
  "spaceReady": false,
  "captureId": "00000000-0000-4000-8000-000000000001",
  "clips": [
    {
      "clipId": "00000000-0000-4000-8000-000000000002",
      "videoUri": "https://example.test/storage/00000000-0000-4000-8000-000000000002?token=...",
      "urlExpiresAt": "2026-12-04T12:30:00Z",
      "startOffsetMs": 4500,
      "durationMs": 3000,
      "fps": 30
    }
  ]
}
```

## 매물의 개인 가구 가져오기

`POST /api/furniture/object-imports`에 `Idempotency-Key`와 아래 JSON을 보냅니다. 성공하면 `204 No Content`를 반환합니다.

```json
{
  "listingId": "00000000-0000-4000-8000-000000000001",
  "objects": [{"objectId": "00000000-0000-4000-8000-000000000002", "name": "의자", "category": "chair"}]
}
```

본인 매물의 현재 공간에서 개인 가구(`PERSONAL`)로 분류된 이동 가능한 물체를 가져올 수 있습니다. 요청의 물체가 모두 유효할 때만 저장합니다. 같은 매물과 물체를 다시 보내면 기존 가구를 사용합니다. 내 가구에서 그 항목을 삭제한 뒤에는 다시 가져올 수 있습니다.

별도 가구 GLB가 있으면 등록된 치수에 맞는 바닥 중심 모델로 변환합니다. 가구 GLB가 없는 물체의 모델과 가져온 가구의 충돌 파일은 치수 상자를 사용합니다. 내 가구에서 조회하는 모델은 다른 방 배치에도 사용할 수 있습니다.

## IKEA 가구 카탈로그

백엔드 JAR를 빌드한 뒤, 서버와 같은 DB 설정·서명 키·`V2_DATA_DIR`를 사용하는 환경에서 가져옵니다. 가져오기 명령만 Python 3.10 이상과 `app/requirements.txt`의 `google-cloud-storage`를 사용합니다. Google Cloud 기본 사용자 인증 정보(ADC)로 버킷을 읽으므로 실행 서비스 계정에 대상 버킷의 **Storage Object Viewer**(`roles/storage.objectViewer`) 권한이 필요합니다.

```bash
uv run --no-project --with-requirements app/requirements.txt \
  python -m app.cli import-catalog --bucket dulleobang-capstone-files --prefix ikea/v1
```

빌드 폴더 밖의 JAR를 사용하면 `--jar /path/to/backend.jar` 또는 `DULLEOBANG_JAR`로 지정합니다. 명령은 내려받은 파일을 임시 디렉터리에 두고 Spring Boot의 오프라인 관리 명령으로 가져옵니다. HTTP 서버를 열지 않습니다.

- `index.json`: 품번 문자열 배열(예: `["00123456"]`) 또는 `items`/`articles` 배열을 가진 객체. 배열 항목을 `{ "article": "00123456" }`로 써도 됩니다. 앞의 0이 보존되도록 품번은 문자열로 둡니다.
- `<article>/meta.json`: `name`, `category`, `dimensions`, `boundingBox`, `quality`, `sourceUrl`과 `sha256`(파일명 → 해시)을 포함합니다. `files` 안에 파일명별 `{"sha256": "…"}`을 넣은 형식도 읽습니다. 치수·경계 상자·품질은 기존 `FurnitureModel` 형식입니다.
- `<article>/model.glb`, `<article>/collision.glb`, `<article>/photo.jpg`: 원본의 SHA-256을 모두 대조한 뒤 두 GLB와 바닥 중심 경계 상자를 검증합니다. 실패한 항목은 게시하지 않고 명령이 중단됩니다. 다시 실행하면 이미 가져온 품번은 갱신되고, 같은 해시의 파일은 중복 저장되지 않습니다. 원본이 바뀌어도 이미 등록한 개인 가구의 모델은 유지됩니다.

| API (`/api` 기준) | 동작 |
|---|---|
| `GET /catalog/furniture` | 이름·품번 `q`, `category`, `cursor`, `limit`으로 조회. 목록에는 썸네일만 포함합니다. |
| `GET /catalog/furniture/{catalogId}` | 해당 항목에 서명된 두 GLB URL이 든 `model`을 포함합니다. |
| `POST /furniture/from-catalog` | `Idempotency-Key`에 요청별 UUID, 본문에 `catalogId`와 선택 `name`을 보내면 모델 버전 1인 `READY` 가구를 반환합니다(201). |

모두 로그인해야 하며, 개인 가구 등록에는 기존과 같이 `TENANT` 역할이 필요합니다. 수납 가구는 현행 `SHELF` 카테고리를 유지합니다. 등록 응답은 가구 상태와 모델 URL을 포함합니다.

모바일 내 가구 응답은 기존 `modelUri`, `dimensions`, `boundingBox`, `collisionMeshUri`를 유지합니다. 카탈로그에서 등록한 가구처럼 전체 모델 정보가 있으면 `model`도 반환합니다.

가구 GLB 좌표의 가로는 X, 높이는 Y, 깊이는 Z에 맞춥니다. 뷰어는 `dimensions`에 맞춰 축별로 크기를 조절하므로 원본도 이 방향으로 내보내야 합니다.

파일 URL이 없거나 만료되면 파일 참조(`model.modelAsset`, `model.collisionAsset`, `thumbnail`)의 `fileId`로 `GET /api/assets/{fileId}/download`를 호출합니다. 이 요청에는 로그인 토큰을 붙이고, 응답으로 받은 15분 유효 서명 URL에는 붙이지 않습니다. `BASE_URL`은 `/api` 접미사 없이 앱에서 접근할 수 있는 서버 주소로 설정합니다.
