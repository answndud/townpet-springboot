# DB와 파일을 함께 백업하고 복구하기

글은 PostgreSQL에, 사진은 MinIO에 있다. 둘을 따로 백업하면 "글에는 사진이 있다고 적혀 있는데 파일이 없는" 백업이 생긴다. 그래서 쓰기를 잠시 멈추고 둘을 같은 시점으로 저장한다.

## 백업 순서

`deploy/backup-portfolio.sh`

1. 새 쓰기를 막고 진행 중인 쓰기가 끝나기를 기다린다.
2. 이미 발급한 업로드 주소가 만료될 때까지 기다린다. 브라우저가 파일 저장소로 직접 올리므로 서버의 쓰기를 막는 것만으로는 부족하다.
3. 파일 목록을 두 번 읽어 같은지 확인하고 DB와 파일을 복사한다. 복사하는 동안 목록이 바뀌면 실패로 처리한다.
4. DB에 적힌 파일과 백업한 파일을 개수, 이름, 크기, SHA-256으로 대조한다.

| 업로드 상태 | 파일이 없을 때 |
|---|---|
| 업로드가 끝남(`READY`, `ATTACHED`) | 백업 실패 |
| 업로드 중(`UPLOADING`) | 허용. DB 기록이 먼저 생기고 파일이 나중에 올라오기 때문이다 |
| 버려짐(`ABANDONED`) | 정상. 오히려 파일이 남아 있으면 실패 |

DB에 없는 파일이 섞여 있어도 실패다.

`deploy/restore-portfolio.sh`는 checksum을 확인한 뒤 복원하고 같은 대조를 다시 한다. 주소를 넘기면 앱 상태, 대표 API, 사진 조회까지 확인한다.

## 실행 경로

```bash
BACKUP_BEFORE_DEPLOY=1 deploy/deploy-netcup.sh
```

`release.yml`로 배포하면 위 flag가 기본으로 켜진다. 공동 VPS의 다른 Compose project는 건드리지 않고 `townpet-backend`만 maintenance 상태로 전환한다.

복구는 명시적인 destructive 확인이 필요하다.

```bash
ALLOW_DESTRUCTIVE_RESTORE=YES \
BACKUP_ROOT=/absolute/path/to/townpet-YYYYmmddTHHMMSSZ \
POSTGRES_CONTAINER=townpet-postgres \
MINIO_CONTAINER=townpet-minio \
POSTGRES_USER=townpet_admin POSTGRES_DB=townpet \
MINIO_RESTORE_ACCESS_KEY="$TOWNPET_MINIO_ROOT_ACCESS_KEY" \
MINIO_RESTORE_SECRET_KEY="$TOWNPET_MINIO_ROOT_SECRET_KEY" \
deploy/restore-portfolio.sh
```

## 배포 전 자동 백업

schema 변경은 이미지를 되돌려도 복구되지 않는다. 그래서 2026-12-24부터 `release.yml`은 이미지를 바꾸기 전에 항상 백업하고, 백업이 실패하면 새 이미지를 받기 전에 멈춘다. 켜는 과정에서 세 문제를 고쳤다.

| 문제 | 수정 |
|---|---|
| 백업용으로 읽은 서버 환경 파일의 이미지 값이 배포할 이미지를 덮어썼다. 옛 이미지를 배포하고도 성공으로 끝났다. | 환경 파일을 subshell에서만 읽어 배포 변수와 분리 (`bbee619`) |
| 회원 한 명의 끝나지 않은 업로드가 checksum 불일치로 전체 백업을 막을 수 있었다. | `UPLOADING`만 허용하고 개수를 manifest에 기록 (`099544e`) |
| 백업은 허용한 "파일 없는 `UPLOADING`"을 복구 마지막 검사가 거부했다. 데이터를 이미 바꾼 뒤에 실패한다. | 복구는 백업에 들어 있는 파일을 기준으로 확인 (`eda4746`) |

첫 번째 문제는 배포 전에 가짜 `docker` 명령으로 script를 끝까지 실행해 찾았다. 운영 backend가 멈춰 백업할 수 없는 긴급 상황에는 `skip_backup` 입력으로만 건너뛴다.

백업하는 동안 쓰기가 멈추며, 업로드가 진행 중이면 최대 약 16분 기다릴 수 있다. 오래된 백업을 자동으로 지우지 않으므로 서버 공간을 따로 확인해야 한다. 수정한 복구 script는 fixture와 문법으로만 확인했고, 실제 복구 연습은 2026-09-07이 마지막이다.

### migration을 넘어 되돌릴 때

백업을 만든 뒤에 새 테이블이 추가됐다면 `pg_restore --clean`만으로는 되돌릴 수 없다. 백업에는 그 테이블이 없어 지우지 못하는데, 외래 키가 기존 테이블의 삭제를 막는다. 좋아요 카운터(`V071`)를 적용한 DB에 그 이전 백업을 복원하려면 새 테이블과 함수, 그 migration 기록을 먼저 지워야 한다. 필요한 SQL은 [PR 20](https://github.com/answndud/townpet-springboot/pull/20)에 있다.

이 방법으로 실제 백업을 복원하는 연습은 아직 하지 않았다.

## 확인한 것

- `scripts/backup-reference-policy-test.sh`가 위 규칙의 경계 15가지를 가짜 DB·MinIO로 확인한다. 실제 데이터는 건드리지 않는다.
- 운영 백업을 새 PostgreSQL·MinIO에 복원해 사진 2장을 포함한 대조와 API 응답을 확인했다(2026-09-07 09:16).
- 규칙을 강화한 뒤에는 만료된 업로드 2건 때문에 백업이 실패했다. 막으려던 상황을 실제로 막은 것이다. 정리한 뒤 새 규칙으로 백업과 복원에 성공했다(13:16, 13:17).

| 실행 시각(UTC) | 환경 | 결과 | duration | 원자료 |
|---|---|---|---:|---|
| 2026-09-07 08:08 UTC | netcup VPS disposable project | 성공: checksum·DB restore·runtime grant·DB/media key 대사·health·discovery API 통과; media 0개 | 3s | VPS restore log와 backup source는 공개하지 않는 운영 artifact |
| 2026-09-07 09:10 UTC | netcup VPS production | 성공: maintenance quiesce 후 PostgreSQL dump·MinIO 2개 mirror·manifest checksum·DB/media key 대사 통과 | 1s | VPS backup manifest와 execution log는 공개하지 않는 운영 artifact |
| 2026-09-07 09:16 UTC | netcup VPS disposable project | 성공: 실제 media 2개 포함 backup의 checksum·DB restore·runtime grant·DB/media key 대사·health·discovery API 통과 | 3s | VPS restore log와 backup source는 공개하지 않는 운영 artifact |
| 2026-09-07 12:24 UTC | netcup VPS production | 실패(의도된 차단): 현재 non-terminal 정책으로 만료 `UPLOADING` 2건의 DB key가 backup media에 없어 중단, maintenance marker cleanup 확인 | 약 40s | 운영 execution log는 공개하지 않는 artifact |
| 2026-09-07 12:26 UTC | netcup VPS disposable project | 실패(의도된 차단): historical backup restore 후 동일한 누락 `UPLOADING` 참조를 감지, 새 volume/network는 종료·삭제 | 약 10s | 운영 execution log는 공개하지 않는 artifact |
| 2026-09-07 13:16 UTC | netcup VPS production | 성공: dry-run 2건·67,282 bytes 확인 후 expired non-attached `UPLOADING` cleanup, 현재 DB/media 정합성 backup 성공 | 4s | VPS backup manifest와 사전 dump는 공개하지 않는 운영 artifact |
| 2026-09-07 13:17 UTC | netcup VPS disposable project | 성공: fresh volume에 checksum·DB restore·runtime grant·DB/media key 대사·media restore 통과; restore-capable credential 명시 | 3s | 운영 execution log와 backup source는 공개하지 않는 artifact |
| 2026-12-23 16:39 UTC | netcup VPS production | 성공: 배포 전 자동 백업 완료 후 이미지 pull 시작 | 35s | [release run 51383912162](https://github.com/answndud/townpet-springboot/actions/runs/51383912162) |

08:08 실행은 사진이 한 장도 없었으므로 파일 복구의 근거가 되지 않는다. 09:10과 09:16은 규칙을 강화하기 전 결과다. 실행 기록과 백업 파일은 공개하지 않는다.

## 확인하지 못한 것

- 서버 자체를 잃는 상황. 백업이 같은 서버에 있고, 다른 곳에 서버를 새로 만드는 연습은 하지 않았다.
- 사용자가 실제로 파일을 올리는 중에 백업하는 상황. 가짜 환경에서만 확인했다.
- 2026-12-24부터 쌓인 배포 전 백업으로 복구하는 연습
