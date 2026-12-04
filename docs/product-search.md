# 상품 검색: Elasticsearch 연결·API·자동 반영

## 이번 단계에서 구현한 범위

- Elasticsearch 9.4.8: Spring Boot 4.1.2가 관리하는 공식 Java 클라이언트 버전과 일치시켰다.
- 상품명 단어 및 단어 앞부분 검색, 영문 대소문자 구분 없음, 여러 검색 단어는 AND 조건.
- 최신 상품 번호 내림차순 정렬, 페이지당 1~100개, 처음 10,000건 범위 조회.
- 관리자만 실행할 수 있는 기존 상품 동기화. 200개씩 읽어 같은 상품 번호로 갱신한다.
- 검색 서버 장애 또는 검색 비활성화 시 503 응답. 기존 상품 조회·입출고 기능은 계속 사용 가능하다.

**상품 등록·수정 자동 반영과 상품 목록 검색창을 연결했다.** 신규 상품과 수정된 상품명은 DB에 저장한 반영 작업을 통해 자동으로 검색에 적용된다. 기존 상품의 최초 반영 또는 인덱스 복구에는 아래 관리자 동기화 API를 사용한다.

## 홈페이지에서 검색하기

로그인한 뒤 `/products.html`에서 상품명을 입력하고 검색 버튼 또는 Enter를 누른다. 공백만 입력하거나 '전체 상품'을 누르면 일반 상품 목록으로 돌아간다. 검색 결과가 없으면 다른 검색어 또는 다시 조회를 안내한다. 등록·수정 후 검색 반영이 완료되기 전에는 잠시 결과가 없을 수 있다.

검색어, 페이지 번호와 표시 개수는 URL에 저장한다. 예를 들어 `/products.html?page=1&size=10&query=키보`는 해당 검색의 두 번째 페이지다. 상품 상세 → 정보 수정 → 상품 상세 → '목록으로' 이동에서도 검색 조건을 전달한다. 검색어는 `URLSearchParams`로 인코딩하고 화면에는 `textContent`로 표시한다.

검색 서비스 장애(503)는 결과 없음(정상 응답 0건)과 구분한다. 장애 안내에서 다시 시도하거나 '전체 상품'으로 원본 목록을 확인할 수 있다. 실패한 요청에서는 이전 결과와 건수를 지워 오래된 정보를 새 결과처럼 표시하지 않는다. 로그인 만료 시 결과를 지우고 로그인 안내로 전환한다.

### 검색 화면 검증 기록

격리된 임시 DB와 Elasticsearch로 다음을 확인했다.

- 상품 23개 중 '키보' 검색 결과 22개, 10개씩 보기에서 3페이지 이동.
- 20개씩 보기로 바꾸면 첫 페이지로 이동하고 같은 검색어 유지.
- 검색 결과 → 상세 → 수정 → 상세 → 목록 복귀 시 검색어와 표시 개수 유지.
- `USB+키보 & <특` 검색어가 URL·화면 이동 후에도 보존되고 특수문자가 HTML로 실행되지 않음.
- Java long 최대 가격이 반올림되지 않고 표시됨.
- 결과 없음, 100자 초과·중복 검색어가 포함된 주소, 조회 범위를 벗어난 페이지 처리.
- 390px·320px에서 가로 넘침 없이 검색·결과 표시.
- 로그아웃 후 뒤로 가기 시 로그인 안내 및 빈 결과 상태 확인.
- 검색 서버 pause 시 503 안내, 이전 결과 행 0개·건수 '—', 일반 목록 23개 조회 가능.
- 서버가 멈춘 동안 새 상품 등록(201)과 상세 조회 성공. 복구 후 수동 동기화 없이 자동 반영됐고 화면 재시도로 새 상품 1개·재고 4개 확인.

## 데이터 흐름

1. PostgreSQL의 상품 번호와 상품명을 Elasticsearch의 `stockflow-products-v2` 인덱스에 반영한다.
2. 검색 요청은 Elasticsearch에서 일치하는 상품 번호와 전체 검색 건수를 얻는다.
3. 찾은 번호로 PostgreSQL을 조회해서 최신 상품명·가격·재고를 응답한다.

검색 인덱스에 가격·재고를 복제하지 않는다. 이름 수정 후 자동 반영이 끝나기 전에는 이전 이름으로 검색될 수 있지만, 응답하는 상품 정보는 원본의 최신 값이다. 반영 지연은 작업 간격·서버 응답·미처리 작업 수에 따라 달라진다.

## 자동 반영 구조

1. 상품 등록·수정과 `search_outbox` 작업 저장을 **같은 DB 트랜잭션**에서 처리한다. 실패하면 둘 다 취소한다.
2. 별도 작업자가 반영 가능한 작업을 최대 100개 읽는다. 상품 저장 트랜잭션의 행 잠금을 잡은 채 Elasticsearch를 호출하지 않는다.
3. 같은 묶음의 같은 상품은 가장 높은 버전만 전송한다. 검색에 보이는 것까지 확인한 뒤 작업을 삭제한다.
4. 검색 서버 장애 시 작업을 삭제하지 않는다. 실패 횟수·다음 재시도 시각을 DB에 남기고 재시도한다.
5. JPA `@Version + 1`을 Elasticsearch 외부 버전으로 사용한다. 같은 버전의 중복 요청과 낮은 버전의 늦은 도착은 덮어쓰지 않고 완료 처리한다. 수동 동기화도 같은 버전 규칙을 사용한다.

로컬 기본값은 작업 종료 후 다음 실행까지 1초, 실패한 묶음의 재시도 대기 5초다. 검색 비활성화 상태에서도 작업은 DB에 남으며, 검색을 활성화하면 처리한다. 재고만 바뀐 경우 검색용 작업은 추가하지 않고 검색 응답의 재고를 PostgreSQL에서 읽는다.

`stockflow.search.auto-sync.enabled=false`로 예약 실행만 멈출 수 있다. `stockflow.search.enabled=false`는 검색 API와 작업 처리를 모두 비활성화한다.

### 기존 데이터와 v2 인덱스

기존 내부 버전과 새 외부 버전을 섞지 않도록 인덱스를 v2로 바꿨다. v1 인덱스는 삭제하지 않는다. 업데이트 후 앱을 재시작하고, 관리자 동기화 API를 **한 번 실행**해 기존 상품을 v2에 반영한다. 새로 등록·수정하는 상품은 이후 자동 반영된다.

로컬 `ddl-auto=update`는 상품의 `version` 열과 Outbox 테이블을 추가한다. `version`은 기존 상품도 0으로 시작하도록 기본값을 지정했다. 외부 배포의 스키마 변경은 별도 마이그레이션으로 관리해야 한다.

재시도 중인 작업 확인 예:

```sql
SELECT id, product_id, product_version, attempts, next_attempt_at, last_error
FROM search_outbox
ORDER BY id;
```

실패 횟수가 계속 늘어나는 작업은 접속 설정·인덱스 매핑 등을 확인해야 한다. 현재는 자동 폐기하지 않고 복구할 때까지 남겨 둔다.

검색기는 기본 단어 분석과 `edge_ngram`을 사용한다. 예를 들어 `무선 키보드`는 `키보`, `무선 키`로 검색할 수 있다. 한국어 형태소 분석, 오타 교정, 단어 중간 부분 검색은 이번 단계 범위에 포함하지 않는다. `*` 같은 문자는 검색 명령으로 해석하지 않는다.

## 로컬 실행

```powershell
docker compose up -d elasticsearch
docker compose ps elasticsearch
.\gradlew.bat bootRun --args='--spring.profiles.active=local'
```

- Elasticsearch 주소: `http://127.0.0.1:19200`
- 로컬 전용 계정: `elastic`
- 로컬 기본 암호: `stockflow_local_search_password`
- 암호를 바꾸려면 처음 기동하기 전에 `STOCKFLOW_ELASTIC_PASSWORD`를 설정한다. 이미 생성한 데이터 볼륨의 암호는 환경변수만 바꿔서 변경되지 않는다.
- 로컬 프로필은 검색을 활성화한다. 기본 프로필에서는 `stockflow.search.enabled=false`여서 Elasticsearch 없이도 기존 기능을 실행할 수 있다.
- `spring.elasticsearch.socket-timeout`을 HTTP 응답 대기 제한에도 명시적으로 적용한다. 로컬 설정은 요청당 10초, 테스트는 5초다. 여러 요청으로 구성된 전체 동기화 작업의 총 제한 시간은 아니다.
- 로컬 Compose는 루프백 포트, 암호 인증, HTTP 연결을 사용한다. 외부 배포에서는 별도의 서비스 계정·암호와 HTTPS 연결을 구성한다.
- 기존 PostgreSQL 서비스와 볼륨은 그대로 사용한다. `docker compose down -v`는 데이터를 지우므로 실행하지 않는다.

## API

| 요청 | 권한 | 설명 |
| --- | --- | --- |
| `POST /api/products/search/sync` | ADMIN + CSRF | 현재 상품들을 검색 인덱스에 반영 |
| `GET /api/products/search?query=키보&page=0&size=10` | USER 또는 ADMIN | 상품 검색 |

동기화 응답 예:

```json
{"indexedCount": 3}
```

검색 응답 형식은 기존 페이지 응답과 같다.

`totalElements`는 전체 검색 건수다. `totalPages`와 `hasNext`는 10,000건 제한 안에서 실제로 요청할 수 있는 페이지를 기준으로 반환한다. 이 제한을 넘는 다음 페이지를 안내하지 않는다.

```json
{
  "content": [{"id": 1, "name": "무선 키보드", "price": 69000, "stockQuantity": 10}],
  "page": 0,
  "size": 10,
  "totalElements": 1,
  "totalPages": 1,
  "hasNext": false
}
```

### PowerShell에서 호출하기

관리자 계정은 [관리자 초기 설정](admin-bootstrap.md)을 참고한다. 아래 예제는 입력받은 자격 증명을 실행 중인 로컬 StockFlow 서버에만 전송한다.

```powershell
$baseUrl = 'http://localhost:8080'
$credential = Get-Credential -Message 'StockFlow 관리자 이메일과 비밀번호'
$csrf = Invoke-RestMethod "$baseUrl/api/auth/csrf" -SessionVariable stockflowSession
$headers = @{}
$headers[$csrf.headerName] = $csrf.token
Invoke-WebRequest "$baseUrl/api/auth/login" -Method Post -WebSession $stockflowSession -Headers $headers -Body @{
    email = $credential.UserName
    password = $credential.GetNetworkCredential().Password
}
# 로그인하면 세션의 CSRF 토큰이 바뀌므로 새로 받는다.
$csrf = Invoke-RestMethod "$baseUrl/api/auth/csrf" -WebSession $stockflowSession
$headers = @{}
$headers[$csrf.headerName] = $csrf.token
Invoke-RestMethod "$baseUrl/api/products/search/sync" -Method Post -WebSession $stockflowSession -Headers $headers
$query = [uri]::EscapeDataString('키보')
Invoke-RestMethod "$baseUrl/api/products/search?query=$query&page=0&size=10" -WebSession $stockflowSession
```

### 오류 응답

- 400: 검색어 누락·공백·100자 초과, 잘못된 페이지 또는 10,000건 범위를 넘는 요청.
- 401: 로그인하지 않은 검색 요청.
- 403: 일반 회원의 동기화 요청 또는 CSRF 토큰 누락.
- 503: 검색 비활성화, 검색 서버 연결 실패 또는 색인 처리 실패. 서버 내부 오류·접속 정보는 응답에 노출하지 않는다.

## 동기화 특성과 다음 단계

동기화는 인덱스를 삭제하지 않고 같은 상품 번호를 버전 조건에 따라 반영한다. 반복 실행해도 중복 문서가 생기지 않는다. 시작 시점의 가장 큰 상품 번호를 상한으로 삼고 200개씩 처리하므로, 실행 중 새 상품이 계속 추가되어도 작업이 끝난다. 동시에 수정된 상품은 자동 작업이 반영하며, 낮은 버전의 수동 동기화가 뒤늦게 최신 값을 덮어쓸 수 없다.

이번 구현은 전체 작업을 한 트랜잭션으로 묶지 않는다. 일부 묶음 반영 후 실패하면 503을 반환하며 이전 묶음은 남는다. 서버 복구 후 다시 동기화하면 된다. 마지막에 한 번 refresh해서 정상 완료 응답을 받은 시점에는 반영된 이름으로 검색할 수 있다.

현재 애플리케이션에는 상품 삭제 API가 없다. DB에서 직접 삭제한 상품의 색인 정리와 인덱스 별칭을 이용한 전체 교체는 별도 작업이다. 직접 삭제하면 검색 전체 건수와 원본 조회 건수가 달라질 수 있으므로, 이 동기화 API를 삭제 복구 도구로 사용하지 않는다.

DB 저장과 검색 서버 쓰기는 별도의 성공 단계다. 작업은 적어도 한 번 전달될 수 있으며, 동일 번호·외부 버전으로 중복 및 역순 반영을 막는다. 상품 목록 검색창은 이 검색 API를 사용한다.

## 검증

자동 반영의 서버 장애·순서 뒤바뀜·중복 처리 재현 기록은 [검색 Outbox 트러블슈팅](troubleshooting-search-outbox.md)에 정리했다.

### 트러블슈팅: 연결은 되지만 응답하지 않는 검색 서버

- 재현: 검색용 테스트 컨테이너를 pause해 연결이 살아 있지만 Elasticsearch가 응답하지 않는 상황을 만들었다.
- 발견: 이번 클라이언트 설정에서는 연결·소켓 설정만으로 해당 HTTP 요청의 대기가 끝나지 않았다. 실행 중인 스레드가 인덱스 존재 확인 요청의 응답을 기다리는 것을 확인했다.
- 수정: `ProductSearchConfiguration`에서 HTTP `RequestConfig`의 `responseTimeout`과 연결 풀 대기 제한을 명시했다.
- 재검증: 같은 pause 상황에서 검색과 동기화는 503으로 종료됐다. 동시에 상품 조회와 입고는 성공했고, 컨테이너 복구 후 검색도 다시 성공했다. 장애 테스트 자체에도 30초 제한을 두어 회귀 시 계속 대기하지 않게 했다.

### 실행 명령

```powershell
.\gradlew.bat test --tests '*ProductSearch*Test'
.\gradlew.bat test bootJar
```

통합 테스트는 실제 Elasticsearch·PostgreSQL Testcontainers를 사용한다. 한글 앞부분 검색, 영문 여러 단어, 최신 원본 정보, 201개 묶음 경계, 반복 동기화, 검색 권한·CSRF, 잘못된 검색 범위, 검색 서버 중지·복구를 검증한다.

참고: [Spring Boot Elasticsearch 설정](https://docs.spring.io/spring-boot/reference/data/nosql.html), [Elasticsearch Docker 설치](https://www.elastic.co/docs/deploy-manage/deploy/self-managed/install-elasticsearch-docker-basic), [검색 refresh 동작](https://www.elastic.co/docs/reference/elasticsearch/rest-apis/refresh-parameter).
