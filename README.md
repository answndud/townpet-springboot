# TownPet Spring Boot

반려생활 커뮤니티 플랫폼 TownPet을 Java·Spring Boot 기반의 모듈형 모놀리스로 재아키텍처한 프로젝트입니다.

기존 서비스의 화면·URL·주요 사용자 흐름은 유지하면서, 인증·권한·데이터 정합성·조회 성능·이벤트 후속 처리·백업과 복구를 Spring Boot와 PostgreSQL 중심으로 다시 설계했습니다. 단순 CRUD 구현보다 **제품 동등성과 운영 가능한 서버를 만드는 과정**에 초점을 둔 개인 프로젝트입니다.

> 공개 데모는 합성 계정·합성 콘텐츠만 사용하는 포트폴리오 sandbox입니다. 실제 개인정보를 수집하거나 포함하지 않습니다.

[사이트 링크 — townpet.cloud](https://townpet.cloud/)

공개 데모의 확인 순서와 합성 데이터 경계는 [`portfolio/demo-guide.md`](portfolio/demo-guide.md)를 참고하세요.

## 한눈에 보기

| 항목 | 내용 |
| --- | --- |
| 프로젝트 | 반려동물 지역 커뮤니티·정보 공유 플랫폼 |
| 역할 | 설계, 백엔드·프론트엔드 개발, 테스트, 성능 측정, 배포·복구 검증 |
| 실제 배포 | [https://townpet.cloud/](https://townpet.cloud/) |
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

원인, 검토한 대안, 빨라지지 않은 경우는 [피드와 인기 목록 개선](portfolio/evidence/feed-read-optimization.md)과 [요청과 SQL 횟수 줄이기](portfolio/evidence/request-reduction.md)에 있습니다. 개선 전 기준선(k6, 실행 계획, VPS 부하 측정)은 [피드 성능 기준선](portfolio/evidence/feed-performance.md)에 있습니다.

### 신뢰성 경계

- **권한 우회 방지:** 인증된 세션 주체와 resource ownership을 함께 검사하고, Staff 기능은 deny-by-default RBAC로 제한했습니다.
- **브라우저 인증:** Browser JWT 대신 Spring Security·Spring Session JDBC·HttpOnly session cookie·CSRF를 사용했습니다.
- **조회수 정합성:** `find → save` 방식의 lost update를 `ON CONFLICT DO UPDATE ... RETURNING` atomic upsert로 교체했습니다.
- **정원·첨부 개수 경합:** 공유 불변식이 있는 변경에 row lock과 database constraint를 적용했습니다.
- **알림 후속 처리:** 핵심 transaction과 부수효과를 분리하고 Spring Modulith Event Publication Registry와 PostgreSQL로 재시도 가능한 publication을 관리했습니다. consumer는 중복 실행에 안전하게 구성했습니다.
- **민감 정보 보호:** 분실·목격의 공개 위치는 저장할 때 약 250m 격자로 낮추고, 정확한 위치와 private media는 공개 응답·검색·로그에서 분리했습니다.

모임 정원 경합의 status 분포와 최종 DB 상태, 부모 row lock과 unique constraint의
역할은 [`portfolio/evidence/gathering-concurrency.md`](portfolio/evidence/gathering-concurrency.md)에
코드·migration·통합 테스트와 함께 기록했습니다.

알림의 at-least-once 재전달, `event_id` 원자적 dedup, publication 완료와 bounded
recovery 경계(기본 최대 3회, netcup recovery 활성화)는
[`portfolio/evidence/notification-delivery.md`](portfolio/evidence/notification-delivery.md)에
코드·migration·통합 테스트와 함께 기록했습니다.

### 실패에서 고친 것

기능이 있다는 것과 실제로 동작한다는 것이 다르다는 점을 확인한 사례입니다. 각 문서에 원인과 수정, 검증한 범위와 한계를 적었습니다.

| 발견한 문제 | 원인 | 기록 |
| --- | --- | --- |
| 비회원 비밀번호를 25번 틀려도 잠기지 않음 | 예외가 실패 횟수 저장까지 롤백 | [계정 잠금과 회원 정지](portfolio/evidence/credential-concurrency.md) |
| 정지한 회원이 기존 세션으로 계속 활동 | 세션 유지, 로그인과 정지의 경합 | [계정 잠금과 회원 정지](portfolio/evidence/credential-concurrency.md) |
| CI가 통합 테스트 23개 클래스 중 9개만 실행 | 손으로 관리한 실행 목록 | [CI 통합 테스트 누락](portfolio/evidence/ci-integration-gap.md) |
| 헤더 하나로 IP별 요청 제한 우회 | 프록시·프레임워크·앱이 믿는 헤더가 다름 | [클라이언트 IP 신뢰 경계](portfolio/evidence/client-address-trust.md) |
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

Redis, Kafka, Elasticsearch와 Kubernetes는 기술 이름을 늘리기 위해 추가하지 않았습니다. 실행 계획, DB 경합, 이벤트 적체를 먼저 측정하고 현재 단일 PostgreSQL 원장과 모듈형 모놀리스가 요구사항을 충족하는 범위에서는 운영 복잡도를 늘리지 않았습니다.

## 구현에서 다룬 문제

### Legacy 동작을 유지하면서 서버를 교체

이번 작업은 새 UI를 만드는 프로젝트가 아니라, 기존 TownPet의 관찰 가능한 동작을 기준으로 서버 아키텍처를 교체하는 작업입니다. 화면·URL·입력 규칙·권한·상태 전이·오류 응답을 parity 기준으로 확인하고, 내부 구현은 Spring 방식으로 재설계했습니다.

### Cursor 기반 피드

offset pagination은 앞 페이지에 새 글이 삽입될 때 중복·누락이 생길 수 있습니다. `(created_at, id)`를 안정적인 정렬 기준으로 삼아 cursor를 API·DB·프론트엔드에 일관되게 적용하고, 피드 조회는 테이블마다 최신순 인덱스로 필요한 건수만 읽습니다.

### 모듈 경계와 데이터 소유권

공통 `Publication`과 분실·장터·돌봄 같은 구조화 aggregate를 분리했습니다. 각 module이 자신의 상태와 불변식을 소유하도록 하여, 하나의 거대한 entity graph와 module 간 JPA association에 의존하지 않도록 했습니다.

### 안전한 공개 데모와 운영

공개 환경에는 versioned synthetic fixture만 주입합니다. 배포는 이미지를 GHCR에서 pull하는 방식으로 구성하고, 배포 직전 PostgreSQL·MinIO paired backup을 만들고, age 암호화, disposable restore와 이미지 rollback rehearsal을 운영 절차에 포함했습니다.

## 검증

기능 경계와 구조를 다음 방식으로 확인합니다.

- Spring Modulith module dependency·ArchUnit layer rule
- PostgreSQL Testcontainers 기반 통합 테스트와 Flyway migration test
- 권한 우회, 다른 사용자 resource 접근, 신고·moderation 경계 테스트
- 조회수 동시 요청 160건을 8개 thread로 실행한 counter 대사
- 모집 정원 경합과 media 첨부 개수 제한 동시성 테스트
- React 사용자 흐름 test, TypeScript가 포함된 Vite build, 필요할 때 Playwright smoke
- k6 기반 public feed·member read·mixed workload smoke
- 백업 복호화, disposable restore, 컨테이너 health check, 이미지 rollback rehearsal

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
