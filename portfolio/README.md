# TownPet portfolio evidence

TownPet은 기존 반려동물 커뮤니티를 Spring Boot와 PostgreSQL로 다시 만들어 혼자 운영하는 서비스다. 이 폴더에는 만들고 운영하면서 고친 문제를 사례별로 적었다.

## 먼저 읽을 순서

1. 저장소 [README](../README.md)에서 화면, 주요 결과, 실행 방법을 확인한다.
2. [architecture.md](architecture.md)에서 모듈 경계와 데이터 소유권을 확인한다.
3. [demo-guide.md](demo-guide.md)에서 사이트를 어떤 순서로 살펴보면 되는지 확인한다.
4. 아래 대표 사례에서 문제 → 선택 → 구현 → 검증 → 한계를 읽는다.

## 대표 사례

- [피드와 인기 목록 개선](evidence/feed-read-optimization.md): 21건을 보여주려고 전체를 읽던 조회를 15~73배 줄인 과정과 쓰기 비용.
- [요청과 SQL 횟수 줄이기](evidence/request-reduction.md): 요청 101번을 1번으로, 직렬 대기 제거, 계정 전환 때 남던 캐시.
- [테스트가 통과하는데 동작하지 않던 기능](evidence/passing-tests-broken-features.md): 위치 공개, 화면과 API의 불일치, 실행되지 않던 롤백, 운영에서만 실패한 배포.
- [피드 부하 측정](evidence/feed-performance.md): 같은 조건에서 k6로 잰 개선 전후 처리량, 예전 기준선의 뜻, 운영 서버 부하 측정.
- [모임 정원 경합](evidence/gathering-concurrency.md): 부모 row lock과 participant unique constraint의 역할 분리.
- [알림 전달·재처리](evidence/notification-delivery.md): at-least-once event 재전달, atomic dedup과 bounded recovery.
- [백업·복구](evidence/backup-restore.md): 운영 DB·media paired backup, disposable fresh restore와 배포 전 자동 백업.
- [계정 잠금과 회원 정지](evidence/credential-concurrency.md): 롤백으로 사라진 실패 횟수, 정지와 겹친 로그인.
- [CI 통합 테스트 누락](evidence/ci-integration-gap.md): 실행되지 않던 테스트를 찾고, 전부 실행하면서 시간을 줄인 과정.
- [클라이언트 IP 신뢰 경계](evidence/client-address-trust.md): 헤더로 요청 제한을 우회하는 두 경로, 운영에서 효과가 없던 첫 수정, Cloudflare 뒤에서 방문자를 구분하는 방법.
- [Java4Shell 대응](evidence/java4shell-response.md): 패치가 없을 때의 완화, 버전 확인과 digest 고정.
- [보안·상태 규칙 점검](evidence/security-review.md): MFA 경로 우회, 공개 설정, 삭제된 글 복구, 한쪽만 적용되던 차단.

## 검증 범위

- CI: 단위 테스트와 전체 통합 테스트, frontend flow 테스트와 TypeScript 포함 production build, 보안·Compose 검사, 테스트된 이미지 digest 생성. 의존성·이미지 취약점 검사는 매주 따로 돌고, browser E2E는 필요할 때 직접 실행한다.
- 배포: CI promotion manifest의 immutable image digest를 netcup VPS에 배포하고 외부 health·discovery·raw HTML·asset 응답과 VPS live critical browser E2E 3개를 확인했다.
- 복구: 실제 운영 backup을 새 PostgreSQL·MinIO 환경에 복원했다. provider 전체 서버 재구축, WAL/PITR과 운영 트래픽 SLA는 검증 범위가 아니다.
- 성능: 피드 개선의 전후 수치는 만든 데이터로 개발 장비에서 쟀고 운영에서는 다시 재지 않았다. 운영 서버에는 개선 전인 2026-09에 최대 40 VU로 15분 동안 읽기 요청을 보냈다. 어느 쪽도 최대 처리량이나 가용성 약속이 아니다.

## 데이터

이메일 인증으로 누구나 가입할 수 있다. 처음부터 있던 글과 회원은 직접 넣은 예시이고, 측정용 데이터는 운영과 분리된 DB에만 넣는다. 사용자 수, 성장률, 가용성은 주장하지 않는다.
