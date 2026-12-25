# 계정 잠금과 회원 정지: 트랜잭션 경계에서 생긴 결함

코드에는 잠금과 정지 기능이 있었지만 실제로는 효과가 없었다. 두 결함 모두 원인은 비즈니스 규칙이 아니라 **언제 커밋되는가**였다.

## 1. 비회원 비밀번호 잠금이 저장되지 않았다

**재현.** 비회원 글의 관리 비밀번호를 25번 연속 틀려도 계속 401이 나왔고, DB의 `failed_attempts`는 0이었다. 5번 틀리면 10분간 잠그는 코드는 이미 있었다.

**원인.** 실패 횟수를 저장한 뒤 같은 `@Transactional` 메서드에서 `ResponseStatusException`을 던졌다. Spring은 `RuntimeException`이 나가면 트랜잭션을 롤백하므로, 방금 저장한 실패 기록도 함께 사라졌다. 글 작성·수정·삭제 경로는 잠금을 확인하지 않고 비밀번호만 비교하고 있었다.

**수정** (`ad07ce8`)

- 비밀번호 확인을 `GuestStepUpService.authenticate` 한 곳으로 모았다.
- 이 메서드와 이를 호출하는 바깥 트랜잭션에 `noRollbackFor = ResponseStatusException.class`를 지정했다. 같은 트랜잭션에 참여하므로 바깥 메서드에도 필요하다.
- 동시에 틀린 요청이 횟수를 서로 덮어쓰지 않도록 비회원 행을 `PESSIMISTIC_WRITE`로 잠그고 읽는다.

**다른 방법.** 실패 기록만 `REQUIRES_NEW`로 저장할 수도 있다. 하지만 바깥 트랜잭션이 이미 같은 행을 잠그고 있으면 스스로를 기다리게 되고, 요청 하나가 DB 연결을 두 개 쓴다.

## 2. 정지한 회원이 계속 활동할 수 있었다

**재현.** 운영자가 회원을 정지하면 새 로그인은 401이었지만, 이미 로그인한 세션으로는 조회(200)와 글 작성(201)이 계속됐다. 세션이 PostgreSQL에 따로 저장되고, 요청마다 계정 상태를 다시 확인하지 않기 때문이다.

정지할 때 세션을 지우는 것만으로는 부족했다. 로그인이나 비밀번호 재설정이 정지와 겹치면 다시 뚫린다.

| 겹치는 작업 | 생기는 문제 | 막은 방법 |
|---|---|---|
| 로그인이 비밀번호를 확인한 직후 정지 | 세션 삭제가 끝난 뒤 새 세션이 저장됨 | 세션 삭제를 정지 커밋 **후**에 하고, 로그인은 세션을 저장한 뒤 계정 상태를 한 번 더 확인 |
| 비밀번호 재설정 도중 정지 | JPA가 모든 열을 쓰면서 `enabled`를 옛값 `true`로 되돌림 | `@DynamicUpdate`로 바뀐 열만 저장 |

두 번째 확인이 의미가 있으려면 세션이 이미 DB에 있어야 한다. 그래서 Spring Session을 `flush-mode: immediate`로 바꿨다. 정지가 먼저 커밋되면 로그인의 재확인이 막고, 로그인이 먼저 저장되면 정지의 세션 삭제가 지운다. (`3a3b46f`, `15c5f34`)

**다른 방법.** 요청마다 계정 상태를 조회하면 가장 단순하지만, 드문 정지를 위해 모든 인증 요청에 조회가 하나씩 늘어난다.

## 검증

`IdentityMemberControllerTest`에서 다음을 확인한다.

- `repeatedGuestAuthorFailuresLockTheCredential`, `repeatedGuestPostFailuresLockTheCredential`: 5번 틀린 뒤에는 맞는 비밀번호도 429
- `sanctionEndsTheMembersSessionsOnly`: 정지된 회원의 세션만 종료
- `loginOverlappingASanctionLeavesNoSession`, `passwordResetOverlappingASanctionKeepsTheMemberDisabled`: 비밀번호 처리 중간에 별도 트랜잭션으로 정지를 끼워 넣어 겹치는 순서를 매번 똑같이 재현

```bash
./gradlew integrationTest --tests com.townpet.identity.IdentityMemberControllerTest
```

## 한계

- 이 테스트는 H2에서 실행된다. 순서가 겹치는 상황은 재현하지만, 여러 요청이 동시에 비회원 행을 잠그는 PostgreSQL 동작은 따로 검증하지 않았다.
- 세션 삭제는 정지가 커밋된 뒤 실행된다. 그 순간 DB 연결이 끊기면 정지는 남고 세션은 지워지지 않을 수 있다.
- `flush-mode: immediate`는 세션 속성을 바꿀 때마다 DB에 쓰므로 쓰기 횟수가 늘어난다. 증가량은 측정하지 않았다.
