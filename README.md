# StockFlow

Java와 Spring Boot로 만든 재고 관리 웹 애플리케이션입니다. 상품 등록·수정, 입고·출고, 변경 이력, 상품명 검색과 재고 대시보드를 제공합니다. **IntelliJ 로컬 실행**과 **별도 클라우드의 공개 HTTPS 실행**을 지원합니다.

## 외부 홈페이지

[StockFlow 홈페이지 열기](https://stockflow-jycj.onrender.com/)

2026-12-16 Render Free 웹 앱·Free PostgreSQL·Elastic Cloud Hosted 체험으로 배포했습니다. 사용자 PC에서 서버를 실행하거나 터널을 유지할 필요가 없습니다. 초기 연결 검사 23항목에 이어, **관리자·시연 데이터·업무 API 75항목, CSV 대조 22항목, 재배포 후 14항목을 각각 통과**했습니다. 외부에는 상품 15개·이력 31건·총 재고 253개가 준비돼 있으며 초기 관리자 생성 설정도 정리했습니다. [외부 시연 순서와 상세 결과](docs/external-demo.md)를 참고합니다. 기존 IntelliJ 로컬 구현과 데이터는 이번 외부 준비 작업에서 변경하지 않았습니다.

Free 웹 앱은 15분 미접속 시 절전하며 다음 접속 때 기동을 기다릴 수 있습니다. 제출 운영 목표는 **2026-12-26까지**이며 영구 운영 주소를 보장하지 않습니다. Render DB 콘솔 만료일은 2027-01-15, Elastic 체험은 생성일에 14일 남음으로 확인했습니다. [배포·검증 기록](docs/render-deployment.md)과 [무료 운영 조건](docs/free-class-demo-plan.md)을 참고합니다.

## 주요 기능

- 관리자: 상품 등록·이름/가격 수정, 입고·출고 처리
- 일반 회원과 관리자: 상품·재고 이력·검색·대시보드 조회
- 재고 보기: 전체·품절(0개)·부족(5개 이하, 품절 포함), DB 전체에서 필터링한 뒤 페이지 이동
- 재고 이력: 현재 페이지를 한국 시간·변경 전후 수량이 담긴 CSV로 다운로드
- 이력 조회 조건: 한국 시간 기준 날짜 범위와 입고·출고·초기 재고 구분, 같은 조건으로 페이지 이동·CSV 다운로드
- 재고 변경과 이력 저장을 같은 트랜잭션에서 처리하고, 동시 출고는 상품 행 잠금으로 보호
- PostgreSQL의 상품 원본과 Elasticsearch의 상품명 검색을 분리
- Transactional Outbox로 검색 작업을 보관하고 장애 복구 후 재시도
- 상품 버전을 사용해 오래된 검색 작업의 덮어쓰기 방지

## 기술 구성

| 구분 | 사용 기술과 역할 |
| --- | --- |
| 서버 | Java 21, Spring Boot 4.1.2, Spring MVC, Bean Validation |
| 인증 | Spring Security, 세션 로그인, 역할 검사, CSRF |
| 데이터 | Spring Data JPA, PostgreSQL 17 |
| 검색 | 로컬 Elasticsearch 9.4.8 / 외부 Hosted 9.5.8, 상품명 접두어·다중 단어 검색 |
| 화면 | HTML, CSS, JavaScript, Fetch API |
| 실행·검증 | Gradle Wrapper, Docker Compose, JUnit, Testcontainers |
| 배포 구성 | Render Free, Elastic Cloud Hosted 체험, Docker, Flyway / 기존 로컬 발표용 Caddy 구성 |

## 로컬 실행

Java 21, Docker Desktop과 IntelliJ가 필요합니다. Docker Desktop이 실행된 상태에서 프로젝트 터미널에서 아래 명령을 실행합니다.

```powershell
cd D:\stockflow
docker compose up -d --wait
```

IntelliJ에서 `StockflowApplication`을 실행합니다.

| 실행 설정 | 값 |
| --- | --- |
| Main class | `com.portfolio.stockflow.StockflowApplication` |
| Module | `stockflow.main` |
| JDK | Java 21 |
| Program arguments | `--spring.profiles.active=local` |

브라우저에서 [로컬 홈페이지](http://localhost:8080)에 접속합니다. 일반 회원은 화면에서 가입할 수 있습니다. 관리자가 없다면 [관리자 초기 설정](docs/admin-bootstrap.md)을 먼저 진행합니다. 일반 회원가입으로 관리자 권한을 선택할 수는 없습니다.

IntelliJ 대신 터미널로 실행할 수도 있습니다.

```powershell
.\gradlew.bat bootRun --args='--spring.profiles.active=local'
```

로컬 PostgreSQL은 `15432`, Elasticsearch는 `19200`, 앱은 `8080` 포트를 사용합니다. 로컬 DB와 공개 발표용 DB는 서로 다른 Docker 볼륨을 사용합니다.

## 테스트

Docker Desktop이 실행된 상태에서 전체 검사를 실행합니다. 통합 테스트는 별도의 테스트 컨테이너를 사용합니다.

```powershell
.\gradlew.bat test --rerun-tasks
```

결과는 `build/reports/tests/test/index.html`에서 확인합니다. 특정 테스트만 실행하면 보고서도 해당 실행 범위로 바뀝니다.

```powershell
# 동시 출고: 재고 10개에 요청 20개, 성공 10건·재고 부족 10건 확인
.\gradlew.bat test --tests '*ProductStockConcurrencyTest'

# 검색 장애 중 원본 저장과 복구 후 검색 반영 확인
.\gradlew.bat test --tests '*ProductSearchIntegrationTest.keepsWritesSuccessfulDuringOutageAndRecoversWithANewProcessor'
```

## 코드와 설계

| 위치 | 내용 |
| --- | --- |
| `src/main/java/com/portfolio/stockflow/product` | 상품·입출고·이력·검색 |
| `src/main/java/com/portfolio/stockflow/member` | 회원·인증·초기 관리자 |
| `src/main/java/com/portfolio/stockflow/dashboard` | 현재 재고 집계와 최근 입출고 |
| `src/main/resources/static` | 웹 화면과 JavaScript |
| `src/test/java` | 도메인·API·권한·동시성·검색 복구 테스트 |
| `compose.yaml` | IntelliJ 실행에 필요한 로컬 DB·검색 서버 |

업무 테이블은 `members`, `products`, `stock_movements`, `search_outbox`입니다. 상품·이력·검색 작업은 함께 저장하며, 외부 검색 호출은 상품 저장 트랜잭션 밖에서 실행합니다. 검색 응답의 가격과 재고는 원본 DB에서 조회합니다.

## 문서

- [최종 포트폴리오의 전체 범위와 완료 기준](docs/portfolio-finalization.md)
- [카드 없는 무료 외부 배포 설정](docs/render-deployment.md)
- [Elastic Hosted 생성과 원격 검색 검증](docs/elastic-cloud-deployment.md)
- [외부 시연 데이터·시연 순서·CSV 대조와 재배포 검증](docs/external-demo.md)
- [IntelliJ 로컬 평가와 시연 순서](docs/local-demo.md)
- [재고 보기와 이력 CSV 사용·검증 방법](docs/stock-filter-and-csv.md)
- [입출고 이력의 기간·구분 조회](docs/history-filters.md)
- [초기 관리자 설정](docs/admin-bootstrap.md)
- [상품 검색 설계](docs/product-search.md)
- [검색 장애 재현과 해결](docs/troubleshooting-search-outbox.md)
- [대시보드 설계와 검증](docs/dashboard.md)
- [선택 사항: 임시 HTTPS 공개 실행](docs/demo-deployment.md)

각 문서의 검증 수치에는 기록 시점이 있습니다. 최신 결과는 직접 실행한 테스트 보고서를 기준으로 확인합니다. 개발 환경에서 재현한 장애·동시성 검증은 운영 성과나 처리 속도 측정과 구분합니다.

관리자 비밀번호, 로컬 배포 설정, DB 백업과 `build/` 산출물은 저장소에 올리지 않습니다. 사용을 마친 뒤 IntelliJ 앱을 종료하고 `docker compose stop`으로 로컬 DB·검색 서버를 정지할 수 있습니다. 데이터 볼륨은 유지됩니다.
