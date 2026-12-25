# 요청 제한을 우회할 수 있던 클라이언트 IP 처리

로그인, 비밀번호 재설정, 비회원 글쓰기는 IP별로 요청 횟수를 제한한다. 그런데 클라이언트가 헤더 하나로 자기 IP를 바꿀 수 있으면 이 제한은 의미가 없다. 같은 결과를 내는 경로가 두 개 있었고, 첫 번째 수정은 운영 설정에서 효과가 없었다.

## 1. `X-Forwarded-For`의 맨 왼쪽을 믿었다

프록시는 요청을 받은 상대의 주소를 이 헤더의 **오른쪽 끝에 덧붙인다**. 왼쪽 값은 클라이언트가 처음부터 넣어 보낼 수 있다.

```text
클라이언트가 보낸 값      프록시가 덧붙인 값
9.9.9.9,                203.0.113.7
^ 이전 코드가 사용        ^ 실제 접속 주소
```

`ClientAddress`를 오른쪽부터 읽으면서 신뢰하는 프록시를 건너뛰고, 처음 나오는 신뢰하지 않는 주소를 사용하도록 고쳤다. 형식이 잘못된 값을 만나면 거기서 멈춘다. (`1f2c686`) 다만 아래 3번 때문에 운영에서는 이 코드까지 헤더가 도달하지 않았다.

함께 고친 것: 이전 코드는 `InetAddress.getByName`으로 헤더 값을 해석했다. 호스트 이름이 들어오면 서버가 DNS를 조회하므로, 요청하는 쪽이 서버의 DNS 조회를 일으킬 수 있었다. IP 형식만 받는 `InetAddress.ofLiteral`로 바꿨다.

## 2. 표준 `Forwarded` 헤더가 그대로 통과했다

당시 운영은 `server.forward-headers-strategy=framework`를 썼다. 이 설정에서는 Spring의 `ForwardedHeaderFilter`가 애플리케이션 코드보다 먼저 `Forwarded: for=` 값으로 접속 주소를 바꾼다. Caddy와 nginx는 이 헤더를 지우지 않았으므로 1번을 고쳐도 우회할 수 있었다.

nginx에서 Spring으로 전달하는 두 경로에 `proxy_set_header Forwarded "";`를 넣어 제거했다. (`c75a739`)

## 3. 첫 번째 수정은 운영에서 실행되지 않았다

`framework` 설정의 `ForwardedHeaderFilter`는 `X-Forwarded-For`도 처리한다. **맨 왼쪽** 값을 접속 주소로 바꾸고 헤더를 숨기기 때문에, `ClientAddress`의 오른쪽부터 읽기는 운영에서 동작하지 않았다. 단위 테스트는 mock 요청을 직접 넣어 필터를 거치지 않았으므로 통과했다.

후속 검증에서 `172.18.0.5`가 `X-Forwarded-For: 9.9.9.9, 203.0.113.7`을 보낸 상황을 필터 적용 전후로 비교해 찾았다. 필터가 있으면 `9.9.9.9`, 없으면 `203.0.113.7`이 나왔다.

그동안 위조를 막은 것은 애플리케이션이 아니라 앞단 Caddy의 기본 동작이었다. `trusted_proxies`를 설정하지 않은 Caddy는 클라이언트가 보낸 `X-Forwarded-For`를 버리고 실제 접속 주소로 새로 쓴다. nginx는 그 뒤에 Caddy 주소를 덧붙이므로 맨 왼쪽 값이 우연히 실제 주소였다. Caddy 없이 nginx를 직접 노출하는 구성(`deploy/compose/portfolio.yml`)에서는 nginx가 클라이언트 값을 그대로 남기므로 이 보호가 없다.

`server.forward-headers-strategy`를 `native`로 바꿨다. Tomcat의 `RemoteIpValve`는 오른쪽부터 읽으면서 사설 대역(`172.16.0.0/12` 포함)의 프록시를 건너뛴다. 표준 `Forwarded` 헤더는 읽지 않는다.

## 4. 위조는 막았지만 방문자를 구분하지 못했다

운영 사이트는 Cloudflare를 거친다. 앞단 Caddy가 보는 접속 주소는 방문자가 아니라 Cloudflare 접속 지점이다. 그래서 IP별 제한이 사실상 접속 지점별 제한이었고, 한 사람이 제한에 걸리면 같은 접속 지점을 쓰는 다른 사람도 함께 막힐 수 있었다.

Caddy의 `trusted_proxies`에 Cloudflare 대역을 넣고, 그 대역에서 온 요청만 `CF-Connecting-IP`로 방문자를 알려줄 수 있게 했다. 이 설정만으로는 두 가지가 부족했다.

- Caddy는 신뢰하는 프록시가 보낸 `X-Forwarded-For`를 유지하고 접속 주소를 뒤에 붙인다. 오른쪽부터 읽는 `ClientAddress`는 여전히 Cloudflare 주소에서 멈춘다.
- 유지된 헤더의 왼쪽에는 방문자가 넣은 값이 남는다. 같은 Caddy를 쓰는 다른 서비스가 맨 왼쪽을 읽는다면 없던 위조 경로가 생긴다.

그래서 `X-Forwarded-For`를 Caddy가 확인한 방문자 주소 하나로 덮어쓰고, `X-Forwarded-Host`와 `X-Forwarded-Proto`도 Caddy가 직접 채우게 했다.

| 요청 경로 | 앱이 받는 방문자 주소(전) | 앱이 받는 방문자 주소(후) |
| --- | --- | --- |
| Cloudflare 경유 | Cloudflare 접속 지점 | 실제 방문자 |
| 서버에 직접 접속하면서 `CF-Connecting-IP` 위조 | 접속 주소 | 접속 주소 |

## 검증

- `ClientAddressTest`: 왼쪽에 넣은 가짜 주소 무시, 신뢰하는 프록시 여러 단계, IPv6, 호스트 이름, 형식 오류, 신뢰하지 않는 접속
- `ProductionForwardedHeadersTest`: `application-production.yml`의 설정값을 읽어 실제 Tomcat 포트에 요청한다. 위조한 `X-Forwarded-For`와 `Forwarded`를 무시하는지, scheme·host·port·secure가 프록시가 알려준 값과 같은지 확인한다. `framework`일 때는 위조 관련 2건이 `9.9.9.9`로 실패했고, scheme·host 확인은 두 설정에서 모두 통과했다. MockMvc는 Tomcat의 이 처리를 거치지 않아 쓰지 않았다.
- 컨테이너로 Caddy 2.11.9 → nginx → 가짜 backend를 구성해(HTTP만 사용) Caddy가 클라이언트의 `X-Forwarded-For`와 `X-Forwarded-Proto`를 덮어쓰고, nginx에 직접 보내면 `X-Forwarded-For`가 남는 것을 확인
- 컨테이너로 Caddy 2.11.4 → nginx → 가짜 backend를 구성하고, Cloudflare 대역의 주소와 그 밖의 주소에서 `CF-Connecting-IP`, `X-Forwarded-For`, `X-Forwarded-Host`, `Forwarded`를 넣어 보내 설정 전후를 비교
- nginx: 가짜 backend를 두고 이전 설정은 `for=9.9.9.9`를 전달하고, 새 설정은 빈 값을 전달하는 것을 확인

```bash
./gradlew test --tests com.townpet.common.ClientAddressTest \
  --tests com.townpet.common.ProductionForwardedHeadersTest
```

## 배운 점과 한계

- 애플리케이션 코드만 봐서는 두 번째 경로를 찾을 수 없다. 프록시, 프레임워크 필터, 애플리케이션이 각각 어떤 헤더를 믿는지 함께 확인해야 한다.
- 코드를 고쳤다는 것과 운영에서 고쳐졌다는 것은 다르다. 헤더처럼 컨테이너와 필터가 먼저 손대는 값은 운영 설정 그대로 실제 서버에 요청해 확인해야 한다.
- `native`는 `TOWNPET_TRUSTED_PROXY_CIDRS`와 별개로 Tomcat 기본 사설 대역 전체를 프록시로 믿는다. 앞단 프록시 없이 노출하면서 접속 주소가 사설 대역으로 보이는 환경에서는 위조가 가능할 수 있다. 이 환경은 시험하지 않았다.
- 운영 서버에서의 동작은 확인하지 않았다. 운영의 nginx는 `X-Forwarded-Proto`를 `http`로 보내므로(TLS는 Caddy에서 끝난다) 애플리케이션은 변경 전후 모두 요청을 HTTP로 본다. 세션 cookie의 `secure`는 설정으로 켜져 있다.
- nginx 확인은 수동이다. 설정에서 이 줄이 사라져도 자동으로 잡는 테스트는 없다.
- Cloudflare 주소 대역은 설정 파일에 고정했다. Cloudflare가 대역을 추가하면 그 주소로 들어온 방문자는 다시 접속 지점 단위로 묶인다. 위조가 통하지는 않는다.
- 4번은 로컬 컨테이너로만 확인했다. 배포 후 운영에서 다시 확인해야 한다.
