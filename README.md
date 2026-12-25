# TownPet

반려동물 보호자가 글을 쓰고, 잃어버린 동물을 찾고, 모임을 여는 커뮤니티 [townpet.cloud](https://townpet.cloud/)의 서버와 화면입니다. Next.js로 만든 기존 서비스를 Java·Spring Boot로 다시 만들었고, 혼자 개발하고 운영합니다.

기능을 늘리는 것보다 **권한, 데이터 정합성, 조회 성능, 배포와 복구가 실제로 동작하는지 확인하는 것**에 시간을 더 썼습니다.

- **조회 성능:** 글 10만 건에서 전체 피드 140ms → 9ms, 인기 목록 148ms → 5ms ([측정](#조회-성능))
- **실패에서 고친 것:** 테스트는 통과하는데 동작하지 않던 기능, 우회할 수 있던 요청 제한과 MFA ([사례](#실패에서-고친-것))
- **운영:** 검사를 통과한 이미지만 배포하고, 배포 전에 백업하고, 실패하면 이전 버전으로 돌아갑니다 ([배포와 복구](#배포와-복구))

[화면](#화면) · [조회 성능](#조회-성능) · [실패에서 고친 것](#실패에서-고친-것) · [지키는 규칙](#지키는-규칙) · [구조](#구조) · [배포와 복구](#배포와-복구) · [실행과 검증](#실행과-검증)

## 화면

| 홈 | 동물별 게시판 |
| --- | --- |
| ![인기글, 찾습니다, 최신글이 있는 홈 화면](portfolio/screenshots/home.png) | ![강아지 게시판의 글 목록](portfolio/screenshots/board.png) |
| **글과 댓글** | **잃어버린 동물 찾기** |
| ![글 본문과 추천, 댓글이 있는 화면](portfolio/screenshots/post.png) | ![찾는 중인 강아지 글과 목격 제보](portfolio/screenshots/lost-found.png) |

<p>
  <img src="portfolio/screenshots/mobile-home.png" width="260" alt="휴대폰 크기의 홈 화면">
  <img src="portfolio/screenshots/mobile-post.png" width="260" alt="휴대폰 크기의 글 화면">
</p>

화면은 2026년 12월 25일 코드에 예시 데이터를 넣고 찍었습니다.

| 영역 | 할 수 있는 일 |
| --- | --- |
| 커뮤니티 | 동물별 게시판, 검색, 인기글, 글·댓글·추천·저장. 가입하지 않아도 비밀번호를 정해 글을 쓸 수 있음 |
| 잃어버린 동물 | 분실·보호 글, 근처 검색, 목격 제보 |
| 이웃 활동 | 거래, 모임, 돌봄, 입양, 봉사, 병원 후기 |
| 회원 | 이메일 인증 가입, 팔로우, 차단, 알림, 탈퇴 |
| 운영자 | 2단계 인증(MFA), 신고 처리, 회원 제재와 해제, 처리 기록 |

이메일 인증으로 누구나 가입할 수 있습니다. 처음부터 있던 글과 회원은 직접 넣은 예시입니다. 살펴보는 순서는 [사이트 살펴보기](portfolio/demo-guide.md)에 있습니다.

## 조회 성능

글 21건을 보여주려고 공개 글 전체와 좋아요 전체를 읽던 조회를, 필요한 만큼만 읽도록 바꿨습니다.

| 항목 | 전 | 후 | 방법 |
| --- | ---: | ---: | --- |
| 전체 피드 p50 | 140.4ms | 9.4ms | 9개 테이블에서 각각 최신 21건만 읽고 합침 |
| 인기 목록 p50 | 148.1ms | 5.1ms | 좋아요 수를 trigger로 유지하고 부분 인덱스로 조회 |
| 전체 피드, 동시 요청 16개 | 36건/s | 668건/s | 위와 같음 |
| 인기 목록, 동시 요청 16개 | 19건/s | 1,212건/s | 위와 같음 |
| 저장한 글 100개 | 요청 101번, SQL 503번 | 요청 1번, SQL 7번 | 목록 API와 일괄 조회로 N+1 제거 |
| 홈에서 글이 보일 때까지 | 1,239ms | 752ms | 로그인 확인을 기다리지 않고 피드를 함께 요청 |

- **측정 조건:** 만든 데이터(글 10만 건, 좋아요 50만~99만 건)로 개발 장비에서 쟀습니다. 홈 화면은 API 응답을 480ms로 고정했습니다. 운영 서버의 속도가 아니라 전후 차이를 보는 값입니다.
- **같은 결과인지:** 피드와 인기 목록은 고치기 전과 후의 응답이 같은지 비교했습니다.
- **대가:** 한 글에 좋아요가 동시에 몰리면(동시 16개) 처리량이 743건/s에서 514건/s로 줄어듭니다. 쓰기보다 읽기가 훨씬 많은 화면이라 이쪽을 택했습니다.

자세한 내용: [피드와 인기 목록 개선](portfolio/evidence/feed-read-optimization.md) · [요청과 SQL 횟수 줄이기](portfolio/evidence/request-reduction.md) · [피드 부하 측정](portfolio/evidence/feed-performance.md)

## 실패에서 고친 것

기능이 있다는 것과 실제로 동작한다는 것은 달랐습니다. 각 기록에 원인과 수정, 확인한 범위와 한계를 적었습니다.

**보안과 개인정보**

| 문제 | 원인 | 기록 |
| --- | --- | --- |
| 비회원 비밀번호를 25번 틀려도 잠기지 않음 | 예외가 나면서 실패 횟수 저장까지 취소됨 | [계정 잠금과 정지](portfolio/evidence/credential-concurrency.md) |
| 정지한 회원이 계속 활동 | 이미 로그인한 세션이 남고, 로그인과 정지가 겹침 | [계정 잠금과 정지](portfolio/evidence/credential-concurrency.md) |
| 헤더 하나로 요청 제한 우회, 막은 뒤에는 여러 방문자가 한 사람으로 묶임 | 프록시와 앱이 믿는 헤더가 다르고, Cloudflare 주소만 보임 | [접속자 IP 판별](portfolio/evidence/client-address-trust.md) |
| 주소를 인코딩하면 운영자 MFA를 건너뜀 | 필터와 라우팅이 주소를 다르게 읽음 | [보안·상태 규칙 점검](portfolio/evidence/security-review.md) |
| 차단당한 회원은 차단한 회원의 글을 계속 봄 | 차단을 한쪽 방향으로만 적용 | [보안·상태 규칙 점검](portfolio/evidence/security-review.md#6-이후에-더-고친-것) |
| 로그아웃 후 다른 계정에 앞사람의 저장 글이 보임 | 브라우저 캐시를 계정 전환 때 비우지 않음 | [요청과 SQL 횟수 줄이기](portfolio/evidence/request-reduction.md#4-빠르게-하려던-캐시가-남의-데이터를-보여줬다) |
| 패치 이미지가 없던 JVM 취약점 | CVE-2026-114938 | [Java4Shell 대응](portfolio/evidence/java4shell-response.md) |

**테스트와 배포**

| 문제 | 원인 | 기록 |
| --- | --- | --- |
| 테스트가 통과하는데 입양 글 등록과 목격 제보가 항상 실패 | 화면이 실제로 보내는 요청을 시험하지 않음 | [테스트가 놓친 버그](portfolio/evidence/passing-tests-broken-features.md) |
| CI가 통합 테스트 23개 클래스 중 9개만 실행 | 실행 목록을 손으로 관리 | [CI 통합 테스트 누락](portfolio/evidence/ci-integration-gap.md) |
| 자동 롤백이 필요한 순간에 실행되지 않음 | 롤백 코드 전에 스크립트가 종료 | [테스트가 놓친 버그](portfolio/evidence/passing-tests-broken-features.md#4-자동-롤백이-필요한-순간에-실행되지-않았다) |
| CI는 통과했는데 운영 배포가 실패 | 운영에만 있는 DB 권한 차이. 고친 롤백이 서비스를 되살림 | [테스트가 놓친 버그](portfolio/evidence/passing-tests-broken-features.md#5-ci를-통과한-배포가-운영에서-실패했다) |
| 배포 전 백업을 켜면 옛 이미지가 배포됨 | 환경 파일이 배포 변수를 덮어씀 | [백업·복구](portfolio/evidence/backup-restore.md#배포-전-자동-백업) |

## 지키는 규칙

- **권한:** 로그인 여부와 글의 주인인지를 따로 검사합니다. 허용 목록에 없는 API는 기본으로 막습니다.
- **로그인:** JWT 대신 서버 세션을 PostgreSQL에 저장합니다. 계정을 정지하거나 비밀번호를 바꾸면 이미 로그인한 기기도 바로 끊을 수 있습니다.
- **위치:** 분실·목격의 공개 위치는 저장할 때 약 250m 격자로 낮춥니다. 정확한 위치는 분실 글 작성자만 볼 수 있고, 볼 때마다 기록이 남습니다.
- **사진:** JPEG와 PNG는 올리기 전에 브라우저에서 다시 그려 촬영 위치 같은 부가 정보를 지웁니다.
- **탈퇴:** 로그인 정보, 프로필, 반려동물, 알림, 저장한 글을 지웁니다. 글과 댓글은 탈퇴한 회원의 것으로 남습니다. 진행 중인 거래·모임·돌봄·분실 글이 있으면 먼저 끝내야 탈퇴할 수 있습니다.
- **모임 정원:** 모임 행을 잠그고 인원을 확인해, 10명이 동시에 신청해도 정원 3명을 넘지 않습니다. 같은 회원의 중복 신청은 unique 제약이 막습니다. ([기록](portfolio/evidence/gathering-concurrency.md))
- **알림:** 댓글 저장과 알림 저장을 나누고, 처리할 일을 DB에 남겨 실패하면 최대 3번까지 다시 시도합니다. 같은 이벤트가 두 번 와도 알림은 하나입니다. ([기록](portfolio/evidence/notification-delivery.md))
- **목록:** 마지막으로 본 글의 시각과 ID로 다음 페이지를 읽습니다. 그 사이 새 글이 올라와도 같은 글이 다시 나오지 않습니다.

## 구조

```mermaid
flowchart TB
    Browser["브라우저"] --> CF["Cloudflare"]
    CF --> Caddy["Caddy\nTLS"]
    Caddy --> Web["nginx\nReact 정적 파일, API 전달"]
    Web --> App["Spring Boot\n모듈로 나눈 서버 하나"]
    App --> PG["PostgreSQL + PostGIS\n데이터, 세션, 이벤트"]
    App --> MinIO["MinIO\n비공개 사진 저장소"]
```

서버는 하나로 배포하고 안에서는 `identity`, `publication`, `engagement`, `discovery`, `lostfound`, `gathering`처럼 기능별 모듈로 나눴습니다. 다른 모듈은 `api` 패키지로만 부를 수 있고, entity나 repository를 직접 쓰면 Spring Modulith·ArchUnit 테스트가 실패합니다. 모듈과 데이터의 관계는 [구조 문서](portfolio/architecture.md)에 있습니다.

| 영역 | 기술 |
| --- | --- |
| 서버 | Java 25, Spring Boot 4.1, Spring Security, Spring Session JDBC, Spring Modulith |
| 데이터 | PostgreSQL 18, PostGIS 3.6, JPA/Hibernate, jOOQ, Flyway, MinIO |
| 화면 | React 19, TypeScript, Vite, React Router |
| 테스트 | JUnit, Testcontainers, ArchUnit, Vitest, Playwright, k6 |
| 배포 | Docker Compose, Caddy, GitHub Actions, GHCR, Cloudflare, netcup VPS |

Redis, Kafka, Elasticsearch, Kubernetes는 쓰지 않았습니다. 세션, 요청 제한, 이벤트 재시도까지 지금 규모에서는 PostgreSQL 하나로 충분하고, 서버를 하나 더 두면 혼자 운영할 때 고장 날 곳이 늘어납니다.

기존 서비스의 화면 49개와 API 55개는 [기준표](src/test/resources/parity/matrix.yaml)로 만들어 하나씩 옮겼고, 옮기지 않은 것은 이유를 적었습니다. API 형식은 [OpenAPI 문서](api/openapi/townpet-v1.yaml)에 있으며, 문서의 경로가 실제 서버에 있는지 테스트가 확인합니다.

## 배포와 복구

1. CI가 테스트하고 만든 이미지를 digest로 지정합니다. 배포할 때 다시 만들지 않습니다.
2. 이미지를 바꾸기 전에 DB와 사진을 함께 백업합니다. 백업에 실패하면 멈춥니다.
3. 새 서버가 정상 응답하지 않으면 이전 이미지로 돌아갑니다. DB 구조가 이미 바뀌었다면 자동으로 돌아가지 않고 멈춥니다.

백업은 빈 환경에 복원해 확인했습니다([기록](portfolio/evidence/backup-restore.md)). 의존성과 이미지의 취약점은 매주 자동으로 검사합니다.

## 실행과 검증

Java 25, Node.js, Docker가 필요합니다. 터미널 두 개를 씁니다.

```bash
# 터미널 1: DB와 서버
docker compose -f deploy/compose/local.yml up -d postgres
./gradlew bootRun --args=--spring.profiles.active=local
```

```bash
# 터미널 2: 예시 데이터와 화면 (서버가 뜬 뒤)
./scripts/seed-local-demo.sh && ./scripts/seed-local-community-demo.sh
cd frontend && corepack pnpm install && corepack pnpm dev   # http://localhost:5173
```

배포 전에는 CI와 같은 검사를 실행합니다.

```bash
./gradlew releaseCheck bootJar                              # 단위·통합 테스트, 모듈 경계 (Docker 필요)
cd frontend && corepack pnpm test && corepack pnpm build    # 화면 테스트, 타입 검사, 용량 확인
```

통합 테스트는 실제 PostgreSQL을 띄워 권한 우회, 동시 신청, DB 구조 변경을 확인합니다. DB 구조를 바꾸면 `./gradlew migrationTest`를, 로그인이나 이동을 바꾸면 Playwright 브라우저 테스트를 더 실행합니다.
