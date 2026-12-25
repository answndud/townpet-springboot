# TownPet Spring Boot

반려생활 커뮤니티 [townpet.cloud](https://townpet.cloud/)의 서버와 화면입니다. Next.js로 만든 기존 서비스를 Java·Spring Boot로 다시 만들었고, 혼자 개발하고 운영합니다.

화면과 주소, 사용 방법은 기존 서비스를 따르고 서버는 새로 설계했습니다. 기능을 늘리는 것보다 **권한, 데이터 정합성, 조회 성능, 배포와 복구를 실제로 확인하는 것**에 시간을 더 썼습니다.

> 이메일 인증으로 누구나 가입할 수 있습니다. 처음부터 있던 글과 회원은 화면을 채우려고 직접 넣은 예시입니다. 살펴보는 순서는 [`portfolio/demo-guide.md`](portfolio/demo-guide.md)에 있습니다.

## 한눈에 보기

| 항목 | 내용 |
| --- | --- |
| 프로젝트 | 반려동물 지역 커뮤니티·정보 공유 플랫폼 |
| 역할 | 설계, 백엔드·프론트엔드 개발, 테스트, 성능 측정, 배포·복구 검증 |
| 핵심 전환 | Next.js/Prisma 서버 → Spring Boot modular monolith/PostgreSQL |
| 제품 범위 | 공개 피드, 검색, 게시글, 댓글, 반응, 북마크, 알림, 신고, 분실·목격, 입양·봉사·돌봄·모임, 미디어 |
| 규모 기준선 | 기존 49개 page, 55개 API route의 주요 사용자 여정과 동작을 기준으로 재작성 |
| 운영 형태 | Caddy(TLS) → nginx(React/Vite 정적 asset·API 프록시) → Spring Boot + PostgreSQL/PostGIS + private MinIO |
| 배포 | Docker Compose, GitHub Actions, GHCR, Cloudflare DNS, netcup VPS |
| API 계약 | [`api/openapi/townpet-v1.yaml`](api/openapi/townpet-v1.yaml) — 로그인·게시글·댓글·반응·피드·비회원 흐름과 오류(problem) 형식. `OpenApiContractTest`가 문서의 모든 경로·메서드가 실제 서버에 있는지 검사합니다 |

## 핵심 결과

### 조회 성능 개선

글 21건을 보여주려고 공개 글 전체와 좋아요 전체를 읽던 조회를, 필요한 만큼만 읽도록 바꿨습니다.

| 항목 | 전 | 후 | 방법 |
| --- | ---: | ---: | --- |
| 전체 피드 p50 | 140.4ms | 9.4ms | 9개 테이블에서 각각 최신 21건만 읽고 합침 |
| 홈 HOT 목록 p50 | 148.1ms | 5.1ms | 좋아요 수를 trigger로 유지하고 부분 인덱스로 조회 |
| 저장한 글 100개 | 요청 101번, SQL 503번 | 요청 1번, SQL 7번 | 목록 API와 일괄 조회로 N+1 제거 |

글 10만 건, 좋아요 99만 건의 합성 데이터에서 잰 값이며 운영 SLA가 아닙니다. 피드와 HOT 목록은 수정 전후 응답이 같은지 비교했습니다. 대신 같은 글에 좋아요가 동시에 몰리면(동시 16개) 처리량이 743건/s에서 514건/s로 줄어듭니다.

여러 명이 동시에 읽을 때도 k6로 비교했습니다. 동시 요청 16개에서 전체 피드는 초당 36건에서 668건, 인기 목록은 19건에서 1,212건으로 늘었습니다. 개발용 Mac에서 잰 값이라 전후 비율만 의미가 있습니다.

원인, 검토한 대안, 빨라지지 않은 경우는 [피드와 인기 목록 개선](portfolio/evidence/feed-read-optimization.md)과 [요청과 SQL 횟수 줄이기](portfolio/evidence/request-reduction.md)에, 측정 조건과 운영 서버 부하 측정은 [피드 부하 측정](portfolio/evidence/feed-performance.md)에 있습니다.

### 신뢰성 경계

- **권한:** 로그인 여부와 글의 주인인지를 따로 검사합니다. 허용 목록에 없는 API는 기본으로 막습니다.
- **로그인:** JWT 대신 서버 세션을 PostgreSQL에 저장합니다. 계정을 정지하거나 비밀번호를 바꾸면 이미 로그인한 기기도 바로 끊을 수 있습니다.
- **조회수:** 값을 읽어 더한 뒤 저장하면 동시 요청에서 일부가 사라집니다. DB가 한 문장으로 더하도록(`ON CONFLICT DO UPDATE`) 바꿨습니다.
- **모임 정원:** 모임 행을 잠그고 인원을 확인해, 10명이 동시에 신청해도 정원 3명을 넘지 않습니다. 같은 회원의 중복 신청은 unique 제약이 막습니다. ([기록](portfolio/evidence/gathering-concurrency.md))
- **알림:** 댓글 저장과 알림 저장을 나누고, 처리할 일을 DB에 남겨 실패하면 최대 3번까지 다시 시도합니다. 같은 이벤트가 두 번 와도 알림은 하나입니다. ([기록](portfolio/evidence/notification-delivery.md))
- **위치 정보:** 분실·목격의 공개 위치는 저장할 때 약 250m 격자로 낮춥니다. 정확한 위치는 분실 글 작성자만 볼 수 있고, 볼 때마다 기록이 남습니다.

### 실패에서 고친 것

기능이 있다는 것과 실제로 동작한다는 것이 다르다는 점을 확인한 사례입니다. 각 문서에 원인과 수정, 검증한 범위와 한계를 적었습니다.

| 발견한 문제 | 원인 | 기록 |
| --- | --- | --- |
| 비회원 비밀번호를 25번 틀려도 잠기지 않음 | 예외가 실패 횟수 저장까지 롤백 | [계정 잠금과 회원 정지](portfolio/evidence/credential-concurrency.md) |
| 정지한 회원이 기존 세션으로 계속 활동 | 세션 유지, 로그인과 정지의 경합 | [계정 잠금과 회원 정지](portfolio/evidence/credential-concurrency.md) |
| CI가 통합 테스트 23개 클래스 중 9개만 실행 | 손으로 관리한 실행 목록 | [CI 통합 테스트 누락](portfolio/evidence/ci-integration-gap.md) |
| 헤더 하나로 IP별 요청 제한 우회, 막은 뒤에는 여러 방문자가 한 사람으로 묶임 | 프록시·프레임워크·앱이 믿는 헤더가 다름, 앞단에 Cloudflare 주소만 보임 | [클라이언트 IP 신뢰 경계](portfolio/evidence/client-address-trust.md) |
| 테스트가 통과하는데 입양 글 등록·목격 제보가 항상 실패 | 화면이 실제로 보내는 요청을 시험하지 않음 | [테스트가 놓친 버그](portfolio/evidence/passing-tests-broken-features.md) |
| 자동 롤백이 필요한 순간에 실행되지 않음 | `set -e`로 롤백 코드 전에 종료 | [테스트가 놓친 버그](portfolio/evidence/passing-tests-broken-features.md) |
| 패치 이미지가 없던 JVM 취약점 | CVE-2026-114938 | [Java4Shell 대응](portfolio/evidence/java4shell-response.md) |
| 배포 전 백업을 켜면 옛 이미지가 배포됨 | 환경 파일이 배포 변수를 덮어씀 | [백업·복구](portfolio/evidence/backup-restore.md#배포-전-자동-백업) |
| 주소 인코딩으로 운영자 MFA 우회 등 5건 | 필터와 라우팅의 경로 해석 차이 등 | [보안·상태 규칙 점검](portfolio/evidence/security-review.md) |

## 아키텍처

```mermaid
flowchart LR
    Browser["Browser"] --> Caddy["Caddy\n80/443 entrypoint"]
    Caddy --> Web["nginx\nReact 정적 파일·API 프록시"]
    Web --> App["Spring Boot\nModular Monolith"]
    App --> PG["PostgreSQL + PostGIS\n영속 원장"]
    App --> MinIO["Private MinIO\n미디어 저장소"]
    App --> Events["Modulith Event Publication\nPostgreSQL 기반 후속 처리"]
    GH["GitHub Actions + GHCR"] --> Caddy
    App --> Logs["Actuator + 구조화 로그"]
```

하나의 Spring Boot 배포 단위 안에서 도메인별 공개 API와 내부 구현을 분리했습니다. 모듈 간에는 JPA entity·repository를 직접 노출하지 않고 식별자, 공개 application API와 event로 연결합니다. Spring Modulith와 ArchUnit 테스트가 순환 의존과 내부 타입 노출을 검증합니다.

주요 모듈은 `identity`, `member`, `publication`, `engagement`, `discovery`, `notification`, `lostfound`, `marketplace`, `care`, `gathering`, `media`, `trustsafety`, `operations`입니다.

## 기술 스택

- **Backend:** Java 25, Spring Boot 4.1, Spring Security, Spring Session JDBC, Spring Modulith, Gradle
- **Persistence:** PostgreSQL 18, PostGIS 3.6, Spring Data JPA/Hibernate, jOOQ, Flyway
- **Frontend:** React 19, TypeScript, Vite, React Router
- **Storage:** private MinIO, presigned URL, PostgreSQL media metadata
- **Testing:** JUnit, Spring Boot Test, Testcontainers, ArchUnit, Vitest, Playwright, k6
- **Delivery:** Docker Compose, Caddy, GitHub Actions, GHCR, Cloudflare DNS, age encrypted backup

Redis, Kafka, Elasticsearch, Kubernetes는 쓰지 않았습니다. 세션, 요청 제한, 이벤트 재시도까지 지금 규모에서는 PostgreSQL 하나로 충분하고, 서버를 하나 더 두면 혼자 운영할 때 고장 날 곳이 늘어납니다.

## 구현에서 다룬 문제

### Legacy 동작을 유지하면서 서버를 교체

기존 화면과 API 목록을 [기준표](src/test/resources/parity/matrix.yaml)로 만들고, 하나씩 옮기면서 빠진 것이 없는지 테스트로 확인했습니다. 옮기지 않기로 한 것은 이유를 함께 적었습니다. 화면·주소·권한은 기존을 따르고, 서버 안쪽은 Spring에 맞게 새로 만들었습니다.

### Cursor 기반 피드

"20개 건너뛰고 다음 20개" 방식은 그 사이 새 글이 올라오면 같은 글이 다시 나옵니다. 마지막으로 본 글의 시각과 ID를 다음 요청에 넣어 그보다 오래된 글을 읽습니다.

### 모듈 경계와 데이터 소유권

일반 글과 분실·거래·돌봄처럼 고유한 상태가 있는 글은 테이블과 모듈을 나눴습니다. 다른 모듈의 entity나 repository는 직접 쓸 수 없고 `api` 패키지로만 부릅니다. 어기면 테스트가 실패합니다.

### 배포와 복구

CI가 검사한 이미지를 digest로 지정해 그대로 배포합니다. 이미지를 바꾸기 전에 DB와 업로드 파일을 함께 백업하고, 백업에 실패하면 배포를 멈춥니다. 새 이미지가 정상 응답하지 않으면 이전 이미지로 되돌립니다. DB 변경은 이미지를 되돌려도 돌아오지 않으므로 백업이 따로 필요합니다.

## 검증

기능 경계와 구조를 다음 방식으로 확인합니다.

- Spring Modulith module dependency·ArchUnit layer rule
- PostgreSQL Testcontainers 기반 통합 테스트와 Flyway migration test
- 권한 우회, 다른 사용자 resource 접근, 신고·moderation 경계 테스트
- 조회수 동시 요청 160건을 8개 thread로 실행한 counter 대사
- 모집 정원 경합과 media 첨부 개수 제한 동시성 테스트
- React 사용자 흐름 test, TypeScript가 포함된 Vite build, 필요할 때 Playwright smoke
- k6 기반 public feed·member read·mixed workload smoke
- 매주 의존성·이미지 취약점 검사(GitHub Actions)
- 빈 서버에 백업을 복원하는 연습(2026-09-07), 이미지 되돌리기 연습

로컬에서는 변경 영역에 맞는 검증만 실행합니다. 배포 전에는 CI와 같은 최소 gate를 한 번 실행합니다.

```bash
./gradlew releaseCheck bootJar

cd frontend && corepack pnpm test && corepack pnpm build
```

`build`에 TypeScript 검사가 포함됩니다. 브라우저 로그인·이동을 바꾼 경우에만 Playwright smoke를 추가하고, schema를 바꾼 경우에만 `./gradlew migrationTest`를 실행합니다. 의존성 설치는 최초 준비 또는 lockfile 변경 때만 필요합니다.

전체 frontend-backend smoke는 API 연결을 바꾸거나 문제가 재현될 때 실행합니다.

```bash
./scripts/frontend-backend-smoke.sh
```
