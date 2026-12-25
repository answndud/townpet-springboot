# 알림을 빠뜨리지 않으면서 한 번만 저장하기

댓글이 달리면 알림을 만든다. 두 작업을 한 트랜잭션에 넣으면 알림 저장이 실패할 때 댓글까지 사라진다. 나누면 댓글은 저장됐는데 알림이 빠질 수 있다.

## 1. 처리할 일을 DB에 남긴다

댓글과 함께 "알림을 만들어야 한다"는 기록을 같은 트랜잭션에서 저장한다(Spring Modulith의 이벤트 발행 기록). 알림은 그 뒤에 따로 만들고, 끝나면 완료로 표시한다. 중간에 서버가 꺼져도 완료되지 않은 기록이 남아 다시 처리할 수 있다.

대신 같은 이벤트가 두 번 처리될 수 있다. 알림을 저장한 직후, 완료로 표시하기 전에 서버가 꺼지는 경우다.

## 2. 두 번 와도 하나만 저장한다

알림에 `event_id`를 넣고 unique 제약을 걸었다. `INSERT ... ON CONFLICT (event_id) DO NOTHING`은 새로 저장하면 1, 이미 있으면 0을 돌려준다.

처음에는 저장 중 무결성 오류가 나면 모두 중복으로 보고 넘어갔다. 그러면 제목이 너무 길거나 받는 회원이 없는 진짜 오류도 성공으로 처리된다. 지금은 `event_id` 중복만 넘기고 나머지는 실패로 남긴다. (`V066`, `NotificationRepository`)

## 3. 재시도는 3번까지만 한다

`EventPublicationRecovery`가 일정 간격으로 완료되지 않은 이벤트를 다시 보낸다. 한 번에 보내는 수와 동시에 처리하는 수를 제한해, 장애 뒤에 밀린 일이 한꺼번에 몰리지 않게 했다.

3번 실패하면 멈춘다. 예외만 보고 잠깐의 장애인지 영원히 안 될 일인지 구분할 수 없어서, 횟수로 끊고 운영자가 확인한다. 이런 이벤트는 `townpet.events.exhausted`로 따로 센다. 밀린 일 숫자에 섞으면 영영 줄지 않아 경보로 쓸 수 없다.

## 확인한 것

PostgreSQL을 쓰는 통합 테스트로 확인했다.

- 같은 이벤트를 트랜잭션 8개에서 동시에 보내도 알림은 1개이고, 이벤트 8개는 모두 완료된다.
- 받는 회원이 없어 실패한 이벤트는, 회원을 만들고 재시도하면 서버를 다시 켜지 않아도 완료된다.
- 3번 실패한 이벤트는 다시 보내지 않고 `exhausted`에만 나타난다.

```bash
./gradlew integrationTest --tests com.townpet.notification.NotificationEventHandlerIntegrationTest
./gradlew integrationTest --tests com.townpet.operations.EventPublicationRecoveryIntegrationTest
```

운영 서버에서도 재시도를 켜 두었다. 운영에서 일부러 장애를 내 본 적은 없고, 메일이 실제로 도착하는지는 이 테스트의 범위가 아니다.
