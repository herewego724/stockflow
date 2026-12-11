# 카드 없는 무료 외부 배포 설정

## 현재 진행 범위

1차 파트는 **저장소 소스 빌드·환경 변수 연결·제한 환경 실행 검증**입니다. Render 서비스와 Elastic Cloud 체험은 아직 생성하지 않았습니다. 실제 외부 주소·계정의 무료 이용 가능 여부·관리형 서비스 연결은 이후 원격 배포에서 확인합니다.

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
