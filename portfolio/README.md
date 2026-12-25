# TownPet portfolio evidence

TownPet은 기존 반려동물 커뮤니티의 관찰 가능한 사용자 흐름을 Spring Boot·PostgreSQL 기반 모듈형 모놀리스로 재구현한 개인 프로젝트다.

## 먼저 읽을 순서

1. 저장소 [README](../README.md)에서 제품 범위와 실행 방법을 확인한다.
2. [architecture.md](architecture.md)에서 모듈 경계와 데이터 소유권을 확인한다.
3. [demo-guide.md](demo-guide.md)에서 공개 sandbox의 확인 순서와 데이터 경계를 확인한다.
4. 아래 대표 사례에서 문제 → 선택 → 구현 → 검증 → 한계를 읽는다.

## 대표 사례

- [피드와 인기 목록 개선](evidence/feed-read-optimization.md): 21건을 보여주려고 전체를 읽던 조회를 15~73배 줄인 과정과 쓰기 비용.
- [요청과 SQL 횟수 줄이기](evidence/request-reduction.md): 요청 101번을 1번으로, 직렬 대기 제거, 계정 전환 때 남던 캐시.
- [테스트가 통과하는데 동작하지 않던 기능](evidence/passing-tests-broken-features.md): 위치 공개, 화면과 API의 불일치, 실행되지 않던 롤백.
- [피드 성능 기준선](evidence/feed-performance.md): 개선 전 fixture, k6 baseline과 query plan, VPS 부하 측정.
- [모임 정원 경합](evidence/gathering-concurrency.md): 부모 row lock과 participant unique constraint의 역할 분리.
- [알림 전달·재처리](evidence/notification-delivery.md): at-least-once event 재전달, atomic dedup과 bounded recovery.
- [백업·복구](evidence/backup-restore.md): 운영 DB·media paired backup, disposable fresh restore와 배포 전 자동 백업.
- [계정 잠금과 회원 정지](evidence/credential-concurrency.md): 롤백으로 사라진 실패 횟수, 정지와 겹친 로그인.
- [CI 통합 테스트 누락](evidence/ci-integration-gap.md): 실행되지 않던 테스트를 찾고, 전부 실행하면서 시간을 줄인 과정.
- [클라이언트 IP 신뢰 경계](evidence/client-address-trust.md): 헤더로 요청 제한을 우회하는 두 경로와, 운영 설정에서 효과가 없던 첫 수정.
- [Java4Shell 대응](evidence/java4shell-response.md): 패치가 없을 때의 완화, 버전 확인과 digest 고정.
- [보안·상태 규칙 점검](evidence/security-review.md): MFA 경로 우회, 공개 설정, 삭제된 글 복구 등 다섯 가지 수정.

## 검증 범위

- CI: 단위 테스트와 전체 통합 테스트, frontend flow 테스트와 TypeScript 포함 production build, 보안·Compose 검사, 테스트된 이미지 digest 생성. 확장 scan과 browser E2E는 필요할 때 수동 실행한다.
- 배포: CI promotion manifest의 immutable image digest를 netcup VPS에 배포하고 외부 health·discovery·raw HTML·asset 응답과 VPS live critical browser E2E 3개를 확인했다.
- 복구: 실제 운영 backup을 새 PostgreSQL·MinIO 환경에 복원했다. provider 전체 서버 재구축, WAL/PITR과 운영 트래픽 SLA는 검증 범위가 아니다.
- 성능: 피드 개선의 전후 수치는 합성 데이터에서 잰 것이며 운영에서 다시 재지 않았다. Feed query-plan 수치는 합성 fixture baseline이며 운영 SLA가 아니다. 별도로 VPS에서 15분·최대 40 VU public-read ramp를 실행했지만, 이것도 SLA나 최대 처리량으로 해석하지 않는다. release 판단은 VPS smoke/live E2E와 CI gate를 기준으로 한다.

## 공개 데모 경계

공개 환경은 합성 계정·콘텐츠만 사용하는 portfolio sandbox다. 실제 개인정보 수집과 공개 가입을 제공하지 않으며, 외부 사용량·성장률·상용 가용성을 주장하지 않는다.
