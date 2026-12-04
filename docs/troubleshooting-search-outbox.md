# 검색 자동 반영: 장애 재현과 해결 기록

이 문서는 **개발·테스트 환경에서 재현하고 검증한 사례**다. 운영 서비스에서 발생한 장애 기록은 아니다. 장애 재현은 격리된 Testcontainers와 비교 인덱스를 사용하며, 서비스 코드에 고의적인 오류를 넣지 않았다.

## 구현 배경

상품 원본은 PostgreSQL, 검색용 상품명은 Elasticsearch에 저장한다. 서로 다른 두 저장소에 대한 쓰기는 한 번의 JPA 트랜잭션으로 함께 확정할 수 없으므로, 검색 장애·재시도·작업 순서 변경을 고려해야 했다.

상품 등록·수정과 `search_outbox` 작업 추가를 같은 DB 트랜잭션에 저장했다. 별도 작업자가 DB에 남은 작업을 읽어 검색에 반영하고, 성공하면 삭제한다. 실패하면 작업과 재시도 시각을 유지한다. 검색용 문서에는 상품 번호·이름만 저장하고, 가격·재고는 검색 응답 시 원본 DB에서 읽는다.

## 사례 1. 검색 서버 중단 중 상품 저장과 반영 누락

### 재현 조건

실제 Elasticsearch 테스트 컨테이너를 pause했다. 네트워크 연결은 남아 있지만 서버가 HTTP 요청에 응답하지 않는 조건이다. 이 상태에서 상품을 등록하고 이름을 수정한 뒤 반영 작업을 실행했다.

### 관찰 결과

- 상품 등록 API: 201 성공.
- 상품 수정 API: 200 성공.
- 반영 작업: 검색 요청 실패 후 작업 2건을 삭제하지 않고 DB에 보관.
- 각 작업의 `attempts`: 1, `last_error`: `SEARCH_UNAVAILABLE`.
- 다음 재시도 시각이 되기 전에 다시 실행하면 처리하지 않음.
- 서버 복구 후 재시도 가능한 시점에 새 작업자 인스턴스로 처리: 2건 완료, 미처리 작업 0건.
- 검색 결과: 최신 이름 1건, 이전 이름 0건, 최신 가격 확인.

실제 테스트 로그 예:

```text
검색 자동 반영 실패: 2건을 2026-12-04T00:55:05.278306600Z 이후 재시도합니다.
```

### 원인과 해결

DB에만 상품을 저장하고 반영 작업을 메모리에 두면, 검색 호출 실패나 작업자 종료 시 변경을 잃을 수 있다. 반대로 상품 저장 중 검색 응답을 기다리면 검색 장애가 상품 저장까지 지연시키거나 실패시킬 수 있다.

반영할 이름과 상품 버전을 Outbox에 영구 저장하고, 외부 HTTP 호출은 상품 트랜잭션 밖에서 실행하도록 분리했다. 원본 저장과 작업 추가는 함께 커밋·롤백된다. 검색 장애는 미처리 작업으로 남아 재시도되며 상품 저장 성공 여부와 분리된다.

### 테스트 증거와 범위

`ProductSearchIntegrationTest.keepsWritesSuccessfulDuringOutageAndRecoversWithANewProcessor`

재시도 시각 검증에는 고정 시계를 사용하고, 대기 기간이 지난 시점의 시계로 새 작업자 인스턴스를 만들었다. 실제 애플리케이션 JVM을 강제 종료한 실험은 아니다. 예약 작업이 수동 호출 없이 상품 등록·수정을 반영하는 동작은 별도의 `SearchOutboxSchedulingTest`에서 실제 시간으로 검증했다.

## 사례 2. 늦게 도착한 이전 이름이 최신 이름을 덮어씀

### 재현 조건과 해결 전 관찰

별도의 `stockflow-unversioned-reproduction` 비교 인덱스에 버전 조건 없이 다음 순서로 썼다.

1. 최신 이름 저장.
2. 늦게 도착한 이전 이름 저장.
3. 문서 조회 결과가 **이전 이름**으로 돌아간 것을 확인.

이 비교는 순서 의존적인 쓰기의 문제를 보여 주기 위한 격리 실험이다. 애플리케이션 인덱스에 잘못된 구현을 넣은 것이 아니다.

### 원인

외부 작업은 지연·재시도 때문에 DB 수정 순서와 다른 순서로 도착할 수 있다. 같은 상품 번호로 덮어쓰기만 하면 마지막 도착 요청이 최신 변경인지 판단할 수 없다.

### 해결과 재검증

상품에 JPA `@Version`을 추가하고, 확정된 상품 버전에 1을 더한 값을 Elasticsearch 외부 버전으로 전달했다. 같은 상품의 기존 버전보다 높은 요청만 받아들이는 `external` 조건을 사용했다.

보호된 인덱스에서는 버전 2의 최신 이름을 쓴 뒤 버전 1의 이전 이름을 전송해도 **최신 이름과 버전 2가 유지**됐다. 수동 전체 동기화와 자동 반영이 섞이는 경우에도 같은 규칙으로 보호했다.

버전 불일치 409 중 `version_conflict_engine_exception`만 이미 처리되었거나 더 최신 변경으로 대체된 작업으로 간주한다. 다른 종류의 오류는 실패로 남긴다.

### 테스트 증거

- `ProductSearchIntegrationTest.demonstratesUnversionedRegressionAndProtectsAgainstOutOfOrderEvents`
- `ProductSearchIntegrationTest.pendingOldEventsCannotOverwriteAManualSync`

## 사례 3. 검색 반영 성공 후 완료 기록 전에 작업자가 중단됨

### 재현 조건

작업을 Elasticsearch에 반영한 뒤, DB의 Outbox 작업은 삭제하지 않았다. 검색 서버에는 성공했지만 작업 완료 확인이 남지 않은 중단 지점을 재현했다. 이후 새 작업자 인스턴스로 같은 DB 작업을 다시 실행했다.

### 해결과 결과

반영 작업의 상품 번호·이름·버전은 저장 시 확정한 불변 값이다. 같은 버전이 다시 도착하면 Elasticsearch는 덮어쓰지 않고 버전 충돌로 거절한다. 이미 반영된 것으로 처리한 뒤 작업을 정리했다.

동일 상품의 검색 문서는 1건, 외부 버전은 그대로 유지됐고 Outbox 작업은 0건이 됐다. 이 방식은 작업이 한 번만 전송된다고 가정하지 않고, 재전송돼도 결과가 안전하도록 처리한다.

### 테스트 증거

`ProductSearchIntegrationTest.safelyReplaysAfterIndexingSucceedsButAcknowledgementIsLost`

## 추가 검증

- 상품·초기 재고 이력·Outbox 작업이 같은 트랜잭션에서 함께 롤백되는지 확인.
- 유효성 검증 실패와 재고만 변경한 경우 불필요한 검색 작업이 생기지 않는지 확인.
- 대기 작업 101건을 100건과 1건으로 나누어 처리해 누락이 없는지 확인.
- 예약 작업이 상품 등록·수정을 별도 API 호출 없이 반영하는지 확인.
- 기존 상품 테이블에 `version`과 Outbox 스키마를 추가할 때 상품 정보를 보존하는지 별도 PostgreSQL 테스트로 확인.

## 재현 명령

```powershell
.\gradlew.bat test --tests '*ProductSearchIntegrationTest.keepsWritesSuccessfulDuringOutageAndRecoversWithANewProcessor'
.\gradlew.bat test --tests '*ProductSearchIntegrationTest.demonstratesUnversionedRegressionAndProtectsAgainstOutOfOrderEvents'
.\gradlew.bat test --tests '*ProductSearchIntegrationTest.safelyReplaysAfterIndexingSucceedsButAcknowledgementIsLost'
.\gradlew.bat test --tests '*SearchOutboxSchedulingTest' --tests '*SearchSchemaMigrationTest'
.\gradlew.bat test bootJar
```

## 포트폴리오 설명 예시

> 상품 원본 DB와 검색 인덱스의 일관성을 위해 Transactional Outbox를 적용했습니다. Elasticsearch가 응답하지 않는 상황을 실제 컨테이너에서 재현해 상품 저장은 성공하고 미처리 작업이 복구 후 재시도되는 것을 검증했습니다. 또한 별도 비교 인덱스에서 역순 도착에 따른 상품명 회귀를 재현하고, 상품 버전을 이용한 외부 버전 검사로 오래된 변경과 중복 재처리를 방지했습니다.

구체적인 실행 설정과 API는 [상품 검색 문서](product-search.md)를 참고한다. 외부 버전 동작은 [Elasticsearch Bulk API 공식 문서](https://www.elastic.co/docs/api/elasticsearch/operation/operation-bulk)를 참고했다.
