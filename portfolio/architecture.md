# TownPet architecture

## Runtime flow

```mermaid
flowchart LR
  Browser --> Caddy[Caddy: TLS]
  Caddy --> Web[nginx: React/Vite static assets]
  Web --> App[Spring Boot modular monolith]
  App --> PG[(PostgreSQL + PostGIS)]
  App --> Media[(Private MinIO)]
  Web -->|presigned URL| Media
  App --> Registry[(Modulith event publication registry)]
  Registry --> Consumers[Notification and follow-up consumers]
```

운영 배포는 Caddy가 외부 진입점이고, web(nginx)은 정적 asset을 제공하면서 API 요청을 backend로 전달하며, backend가 HTTP 계약과 business rule을 소유한다. PostgreSQL이 domain state와 event publication의 source of truth이고 MinIO에는 private media만 둔다.

## Module ownership

`identity`, `member`, `publication`, `engagement`, `discovery`, `notification`, `lostfound`, `marketplace`, `care`, `gathering`, `media`, `trustsafety`, `operations`는 각각 공개 application API와 내부 구현을 분리한다. module 사이에는 JPA entity·repository를 직접 노출하지 않고 식별자, 공개 application API 또는 event로 연결한다.

## Focused data relationships

```mermaid
erDiagram
  MEMBER ||--o{ PUBLICATION : authors
  PUBLICATION ||--o{ ENGAGEMENT_REACTION : receives
  PUBLICATION ||--o| ENGAGEMENT_LIKE_COUNT : counted
  PUBLICATION ||--o{ ENGAGEMENT_BOOKMARK : bookmarked
  MEMBER ||--o{ NOTIFICATION : receives
  GATHERING ||--o{ GATHERING_PARTICIPANT : contains
  MEMBER ||--o{ GATHERING_PARTICIPANT : joins
  GATHERING {
    uuid id PK
    int capacity
  }
  GATHERING_PARTICIPANT {
    uuid gathering_id FK
    uuid member_id FK
  }
```

모임 aggregate의 capacity는 부모 row lock으로 보호하고, `(gathering_id, member_id)` unique constraint는 동일 회원 중복을 막는다. 알림은 publication event id를 unique key로 사용해 재전달을 atomic하게 dedup한다. 글별 좋아요 수는 반응과 같은 transaction의 DB trigger가 갱신하고, 인기 목록은 이 값의 부분 인덱스를 읽는다.

## Evidence links

- 모듈·계층 경계: `src/test/java/com/townpet/architecture/ModularityTest.java`
- 피드 조회: `src/main/java/com/townpet/discovery/FeedController.java`, `src/main/java/com/townpet/discovery/CommunityFeedQuery.java`, `portfolio/evidence/feed-read-optimization.md`
- 모임 정합성: `src/main/java/com/townpet/gathering/GatheringService.java`, `portfolio/evidence/gathering-concurrency.md`
- 이벤트 후속 처리: `src/main/java/com/townpet/notification/NotificationEventHandler.java`, `portfolio/evidence/notification-delivery.md`
- 인증·세션 정합성: `src/main/java/com/townpet/identity/SessionRevocationService.java`, `portfolio/evidence/credential-concurrency.md`
- 클라이언트 IP: `src/main/java/com/townpet/common/ClientAddress.java`, `portfolio/evidence/client-address-trust.md`
- 배포·복구: `deploy/deploy-netcup.sh`, `deploy/backup-portfolio.sh`, `portfolio/evidence/backup-restore.md`
