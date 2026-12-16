# 카드 없는 무료 외부 배포 설정

## 현재 진행 범위

1차 파트의 제한 환경 실행 검증에 이어, 2026-12-16 **Render Free 웹 앱을 배포**했습니다. [공개 홈페이지](https://stockflow-jycj.onrender.com/)와 Render Live 상태를 확인했고 외부 HTTPS 검사 23항목을 통과했습니다. DB는 Available이며 외부 직접 접속은 차단했습니다. Elastic Hosted `stockflow-search`(9.5.8, Singapore)는 Healthy입니다. [검색 서버 단독 검증 결과](elastic-cloud-deployment.md)와 아래 전체 앱 연결 검사 범위를 구분합니다. 관리자·시연 데이터와 외부 전체 업무 흐름 검증은 아직 남아 있습니다.

외부 운영 목표 기간은 2026-12-18~2026-12-26입니다. 무료 서비스의 생성·체험 시작일은 실제 배포 시 결정하고, 시연 전 사전 검증을 마칩니다. 전체 일정과 제약은 [무료 운영 계획](free-class-demo-plan.md)을 참고합니다.

## 추가한 설정

| 파일 | 역할 |
| --- | --- |
| `Dockerfile.render` | Java 21 빌더에서 소스를 컴파일하고 JRE 실행 이미지로 JAR만 복사 |
| `Dockerfile.render.dockerignore` | 소스·Gradle Wrapper만 빌드 컨텍스트에 포함 |
| `render.yaml` | Free 웹 앱·Free PostgreSQL 17, 같은 리전과 DB 속성 연결 |
| `application-render.yaml` | 외부 DB·검색 주소, TLS DB 연결, Render 포트와 작은 커넥션 풀 |

기존 `Dockerfile`은 로컬에서 만든 `build/libs` JAR로 배포할 때 사용합니다. 새 파일은 로컬 JAR 없이 GitHub의 소스만으로 빌드합니다.

```powershell
docker build -f Dockerfile.render -t stockflow:render-check .
```

실행 이미지는 `prod,render` 프로필을 활성화합니다. `prod`의 Flyway 마이그레이션, JPA `validate`, 세션 쿠키와 프록시 헤더 설정을 사용하고 `render`가 접속 정보와 포트를 덮어씁니다. 실행 포트는 Render가 제공하는 `PORT`, 기본값은 `10000`입니다. 준비 상태 확인 경로는 `/api/ready`입니다.

## DB와 검색의 연결 값

`render.yaml`은 다음 값을 PostgreSQL 서비스에서 자동으로 받습니다. 비밀번호를 파일에 직접 넣지 않습니다.

| 환경 변수 | Render DB 속성 |
| --- | --- |
| `STOCKFLOW_DB_HOST` | `host` |
| `STOCKFLOW_DB_PORT` | `port` |
| `STOCKFLOW_DB_NAME` | `database` |
| `STOCKFLOW_DB_USER` | `user` |
| `STOCKFLOW_DB_PASSWORD` | `password` |

앱과 DB는 같은 리전에 두고 내부 주소로 통신합니다. DB URL은 `sslmode=require`로 암호화 연결을 요구합니다. DB의 `ipAllowList: []`는 외부 IP의 직접 접속을 닫습니다.

검색 연결은 실제 Elastic Cloud **Hosted** 배포를 준비한 후 다음 값을 Render의 비밀 환경 변수 입력란에 넣습니다.

- `STOCKFLOW_ELASTIC_URI`: Elastic 콘솔에서 복사한 Elasticsearch의 **HTTPS 엔드포인트**. Kibana 주소나 Cloud ID를 대신 넣지 않습니다.
- `STOCKFLOW_ELASTIC_PASSWORD`: 해당 Hosted 배포의 `elastic` 사용자 비밀번호.

이 두 항목은 `sync: false`로 지정했습니다. Blueprint 파일에는 실제 값이 없습니다. 원격 Elasticsearch의 버전·HTTPS 인증서·인증과 검색 반영은 실제 배포 때 재검증합니다.

## 초기 관리자와 데이터

기본값은 `STOCKFLOW_BOOTSTRAP_ADMIN_ENABLED=false`입니다. 새 외부 DB의 관리자를 만들 때 Render 환경 변수에 아래 값을 임시로 설정한 뒤 수동 배포합니다.

- `STOCKFLOW_BOOTSTRAP_ADMIN_ENABLED=true`
- `STOCKFLOW_BOOTSTRAP_ADMIN_EMAIL`: 제출용 관리자 이메일
- `STOCKFLOW_BOOTSTRAP_ADMIN_PASSWORD`: 조건에 맞는 비밀번호
- `STOCKFLOW_BOOTSTRAP_ADMIN_NAME`: 표시할 이름

생성·로그인을 확인한 뒤 `ENABLED=false`로 바꾸고 이메일·비밀번호·이름 입력을 제거한 후 다시 배포합니다. 사용자 데이터는 외부 PostgreSQL에 남습니다. 실제 비밀번호와 계정 설정 파일은 GitHub와 포트폴리오에 넣지 않습니다.

## 메모리와 기동

작은 실행 환경을 위해 힙을 컨테이너 메모리의 50%로 제한하고 Serial GC를 사용합니다. 메타스페이스·코드 캐시·스레드 스택에도 한도를 두었습니다. `TieredStopAtLevel=1`은 낮은 CPU에서 초기 컴파일 부담을 줄이기 위한 설정입니다. 실제 서비스의 처리량 향상을 측정했다는 의미는 아닙니다.

Render 무료 웹은 미접속 시 절전 상태가 됩니다. 시연 전에 미리 접속하고 `/api/ready`와 로그인·검색까지 확인합니다. 로컬 제한 환경의 관측 시간을 원격 환경의 기동 시간 보장으로 해석하지 않습니다.

## 자동 배포와 생성 시점

`autoDeployTrigger: "off"`로 두어 커밋마다 자동 배포가 발생하지 않게 했습니다. 이 설정은 **최초 서비스 생성 자체를 막지는 않습니다**. 지금은 Blueprint를 실제 계정에 적용하지 않습니다.

2026-12-16 DB와 웹 앱을 UI에서 별도로 생성했으므로, 이후 Blueprint를 새로 적용하기 전에 기존 서비스와 중복되지 않는지 확인합니다. 수동 생성 DB의 실제 이름·사용자·호스트를 콘솔에서 읽어 앱에 연결하며 YAML의 예시 이름과 같다고 가정하지 않습니다. 생성 직전 Free와 합계 $0를 다시 확인합니다. 특히 DB 리전 변경은 무료 선택을 초기화할 수 있습니다.

## 2026-12-16 공개 웹 앱 배포와 검사

- 공개 주소: **https://stockflow-jycj.onrender.com/**
- 소스: Public `herewego724/stockflow`, `main`의 `91dce697643d3d0ba6aaf5b6eccfc27aed251aa4`
- 웹: Free, 0.1 CPU, 512MB RAM, Singapore, Auto-Deploy Off. 카드 입력 없이 생성했습니다.
- Dockerfile: `./Dockerfile.render`, 컨텍스트 `.`, 프로필 `prod,render`, 포트 `10000`, 준비 경로 `/api/ready`
- 환경 변수 10개를 중복·빈 값 없이 설정했습니다. DB와 Elastic 비밀번호는 환경 변수로만 전달하고 공개 코드·문서에 넣지 않았습니다. 초기 관리자 생성은 `false`입니다.
- 실제 DB 내부 주소의 `sslmode=require` 연결 성공과 Flyway 초기 마이그레이션 1건 성공을 로그로 확인했습니다. `/api/ready`는 공개 HTTPS에서 `200 {"status":"UP"}`을 반환했습니다.
- Render 최종 상태 **Live**, 브라우저 로그인 화면과 정적 스타일 표시를 확인했습니다. 기존 사용자 PC의 Docker나 SSH 터널을 사용하지 않습니다.

공개 HTTPS에서 **23항목 통과, 실패 0**입니다. 범위는 다음과 같습니다.

| 범위 | 확인 내용 |
| --- | --- |
| 기동·화면 | 검증된 HTTPS, DB 준비 UP, 로그인 HTML·CSS, 검사 후 준비 상태 유지 |
| 인증·회원 | 일반 회원 가입, 잘못된 가입 400, 중복 가입 409, 비밀번호 오류 401, 로그인 204, 세션 사용자·USER 역할 |
| 보안 | 비로그인 조회·변경 401, 로그인 후 CSRF 없는 변경 403, 유효 CSRF를 보낸 USER의 상품 쓰기 403, Secure·HttpOnly·SameSite=Lax |
| 실제 데이터 연결 | PostgreSQL 상품 필터·대시보드의 초기 0건 일치, Spring에서 Elastic Hosted로 검색 요청 성공과 0건 응답 |
| 경계·종료 | 잘못된 페이지·빈 검색어 400, 로그아웃 204, 로그아웃 후 401 |

새 외부 환경에 일반 회원 `render-viewer@example.com`을 만들었으며 비밀번호는 로컬의 Git 제외 파일 `deploy/.env.render-accounts`에만 보관합니다. 상품·재고 이력은 아직 0건입니다. 관리자 상품 등록·입출고·조건별 이력·CSV·Outbox 반영은 다음 데이터 준비 단계의 검사입니다. 빈 검색 결과만으로 실제 상품 검색 전체가 검증됐다고 기록하지 않습니다.

상세 결과는 Git 제외 경로 `build/render-live-check/result.json`에 있습니다. Java 전체 테스트 265건, 검색 서버 단독 검사 14항목과 합산하지 않습니다. 애플리케이션 코드를 수정하지 않았으므로 이 배포 확인을 이유로 기존 Java 테스트를 반복 실행하지 않았습니다.

검사 스크립트 초안에는 PowerShell 예약 변수와의 이름 충돌이 있어 1항목 후 중단됐고, 비로그인 변경 요청에 403을 기대한 가정도 실제 401과 달랐습니다. 변수명을 고치고 비로그인 인증 검사와 로그인 후 CSRF 검사를 분리해 23항목을 통과했습니다. 이들은 검사 코드의 수정 이력이며 앱의 장애나 보안 취약점 사례로 포트폴리오에 넣지 않습니다. 첫 실패 기록도 같은 로컬 폴더에 보존했습니다.

## 2026-12-16 DB 네트워크 설정 확인

- DB: Available, PostgreSQL 17.12, Singapore, Free, 1GB. 콘솔 만료일은 2027-01-15입니다.
- 사용자 승인 후 이 DB의 외부 IP 허용 목록을 비웠습니다. 워크스페이스나 다른 서비스의 규칙은 변경하지 않았습니다.
- 저장 후 새로고침하여 외부 허용 IP 0개와 외부 트래픽 차단 문구를 재확인했습니다. 콘솔 검증기에 예시 IP `203.0.113.10`을 넣으면 접근 불가로 판정합니다.
- 내부 호스트·포트·DB 이름과 내부 연결 URL은 계속 제공됩니다. 웹 앱 생성 양식도 같은 Singapore 리전이며 Free 선택, `Dockerfile.render`, `/api/ready`가 유지됩니다.
- 홈페이지의 공개 HTTPS 경로와 DB의 외부 연결 경로는 별개입니다. 실제 홈페이지 주소·내부 DB 쿼리는 웹 앱 배포 후 검증합니다. 이번 검증은 콘솔 설정 확인이며 실제 네트워크 연결 테스트를 통과했다는 뜻은 아닙니다.

실제 생성 때 앱·DB가 모두 **Free**인지 확인합니다. 카드 등록이나 유료 플랜이 필요한 흐름은 사용하지 않습니다. Render 웹·DB와 Elastic 체험의 만료·사용 한도가 12월 26일까지의 제출 조건에 맞는지 계정 화면에서 확인합니다.

## 2026-12-11 설정 검증 결과

실제 원격 배포에 앞서 별도 로컬 Docker 환경으로 확인했습니다.

| 검사 | 결과 |
| --- | --- |
| 소스만으로 Docker 이미지 빌드 | 통과. 로컬 JAR·계정 파일 없이 빌드 |
| Render 공식 JSON 스키마 구조 검사 | 통과. 서비스 생성 API 검증과는 구분 |
| 기존 `ProductionConfigurationTest` | 4건 통과, 실패·오류·건너뜀 0 |
| 로컬 HTTPS 실행 확인 | 14항목 통과 |
| 앱 컨테이너 재생성 후 재검증 | 7항목 통과 |

512MiB 메모리·0.1 CPU·추가 스왑 없음 조건에서 확인했습니다. 최종 검증 기록의 최대 메모리는 259.4MiB였고 메모리 부족 종료는 없었습니다. 낮은 CPU에서 초기 기동이 약 195초 걸려 C1 컴파일 옵션을 추가했고, 재생성 후 약 110초를 관측했습니다. 각 1회 로컬 관측으로, 통제된 성능 벤치마크나 Render 기동 시간 보장은 아닙니다.

실행 확인에는 HTTPS 세션의 Secure·HttpOnly·SameSite, 로그인과 역할, CSRF 거절, 등록·입출고·부족 거절과 롤백, 재고 필터, 날짜·구분 이력, 자동 검색 반영과 집계 대조를 포함했습니다. 재생성 후에는 초기 관리자 생성 환경 변수를 제거해도 기존 계정·상품·이력·검색 결과가 유지되는지 확인했습니다. Flyway 성공 이력은 1건으로 유지됐고 앱의 DB 연결이 TLS를 사용했습니다.

HTTPS는 로컬 테스트 인증서를 사용하는 프록시로 확인했습니다. 검색은 격리된 Elasticsearch의 기본 인증 연결을 확인했으며, 실제 Elastic Cloud의 HTTPS·버전·계정은 다음 원격 단계에서 검증합니다. 테스트가 사용자 로컬 DB에 영향을 주지 않았으며 기존 상품 15개·이력 31건·계정 2개·총 재고 253개를 유지했습니다.

4건은 기존 Java 테스트의 일부이고, 14항목·7항목은 별도 실행 확인입니다. 이들을 전체 Java 테스트 265건에 더하지 않습니다. 상세 기록은 로컬 `build/render-prep/result.json`, 회귀 보고서는 `build/render-prep/test-report/index.html`에 있습니다. 이 작업 경로는 Git에서 제외합니다.

## 참고

- [Render Blueprint 명세](https://render.com/docs/blueprint-spec)
- [공식 JSON 스키마](https://render.com/schema/render.yaml.json)
- [Render Docker 빌드](https://render.com/docs/docker)
- [내부 네트워크](https://render.com/docs/private-network)
- [Render 무료 플랜](https://render.com/docs/free)
