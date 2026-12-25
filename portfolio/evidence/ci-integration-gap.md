# CI가 통합 테스트 일부를 실행하지 않던 문제

## 문제

비회원 글과 댓글에서 다음 결함을 찾았다.

| 동작 | 실제 결과 | 원인 |
|---|---|---|
| 비회원 글에 댓글·공감·북마크 | 404 | 회원 작성자 ID가 `null`인 것을 "글이 없다"로 해석 |
| 회원이 비회원 댓글을 수정·삭제 | 500 | DB 열은 `null`을 허용하는데 entity에는 표시가 없어 `NullPointerException` |
| 다른 글의 주소로 댓글 수정 | 성공 | URL의 글 ID를 확인하지 않음 |

회귀 테스트를 추가하려다 더 큰 문제를 알게 됐다. **댓글 테스트는 CI에서 실행되지 않고 있었다.** 배포 검사를 빠르게 하려고 2026-10-14에 통합 테스트 목록을 손으로 골라 두었고, 전체 23개 클래스 중 9개만 들어 있었다. 댓글·공감·북마크·미디어·회원 관계·알림 테스트가 빠져 있었지만 CI는 계속 초록색이었다.

기존 테스트가 위 세 경우를 다루지는 않았으므로, CI가 전부 실행했더라도 이 결함을 바로 잡지는 못했을 것이다. 문제는 새 회귀 테스트를 추가해도 CI가 실행하지 않는다는 점이었다.

## 수정

1. **실행 대상을 태그로 정한다** (`a3b24a8`). 클래스 이름 목록을 없애고 `@Tag("integration")`으로 고른다. 새 통합 테스트는 build 파일을 고치지 않아도 CI에 포함된다.
2. **결함을 고치고 회귀 테스트를 붙인다** (`dabdf66`, `ecf89ab`, `3c8ca00`). "글이 있는가"와 "회원 작성자가 있는가"를 `ActivePublication`에서 분리했다. entity의 `@Nullable`을 DB와 맞춰 NullAway가 같은 실수를 컴파일할 때 잡게 했다.
3. **전부 실행해도 느리지 않게 한다** (`87be916`). 클래스마다 PostGIS 컨테이너를 띄우던 15개 클래스가 컨테이너 하나를 함께 쓴다. 테스트 간 격리는 Spring context마다 새 데이터베이스를 복제해 유지한다.

| 통합 테스트 82개, 로컬, build cache 없음 | 시간 |
|---|---:|
| 변경 전 | 3분 45초 |
| 변경 후 (2회) | 2분 01초, 2분 16초 |

## 검증

- `CommentControllerTest`: `membersAndGuestsCanInteractWithGuestAuthoredPublications`, `membersCannotEditOrDeleteGuestComments`, `commentEditRequiresTheCommentToBelongToThePathPublication`
- 이후 CI는 `./gradlew releaseCheck`에서 `test`와 `integrationTest`를 모두 실행한다.

## 한계

- 태그를 빠뜨린 DB 테스트는 빠른 테스트 쪽에서 실행된다. 누락되지는 않지만 Docker가 없는 환경에서 실패한다.
- 컨테이너를 공유하므로 PostgreSQL 서버 자체의 설정을 바꾸는 테스트는 별도 컨테이너를 써야 한다.
