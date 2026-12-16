# 기말 과제의 로컬·무료 외부 실행 계획

## 현재 상태와 일정

- 수업 시연: **2026-12-18(금)**
- 외부 홈페이지 접근이 필요한 기간: **2026-12-18~2026-12-26**
- 저장소: [herewego724/stockflow](https://github.com/herewego724/stockflow), Public 공개 유지
- 조건: 사용자 PC를 꺼도 외부에서 접속, 카드 등록과 유료 서비스 이용 없음
- 현재 상태: 2026-12-16 Render 웹 앱이 **Live**, 무료 DB는 **Available**, DB 외부 직접 접속은 차단했습니다. Elastic Hosted는 **Healthy**입니다. [공개 홈페이지](https://stockflow-jycj.onrender.com/)에서 가입·로그인·DB 조회·검색 연결 등 23항목을 통과했습니다. 관리자·상품·이력 시연 데이터와 외부 전체 업무 검증은 아직 남아 있습니다.

로컬 실행은 [README](../README.md#로컬-실행)를 따릅니다. 로컬 DB와 외부 제출용 DB는 별도로 운영하고, 계정·비밀번호·DB 백업은 공개 저장소에 올리지 않습니다.

## 카드 등록 없는 무료 운영 후보

| 역할 | 후보 | 확인한 무료 조건 |
| --- | --- | --- |
| Spring 웹 앱 | Render Free Web Service | 무료 플랜과 기본 HTTPS 주소. 15분간 요청이 없으면 절전, 다음 접속 시 약 1분 기동 |
| 상품·회원·이력 DB | Render Free Postgres | 1GB, 생성 후 30일 만료 |
| Elasticsearch | Elastic Cloud Hosted 무료 체험 | 14일 체험, 카드 불필요. 실제 계정 이용 자격과 버전은 배포 전에 확인 |

영구 무료 서버가 아니라 **필요한 제출 기간을 무료 플랜과 체험 기간 안에서 운영하는 계획**입니다. Render·Elastic 계정의 이용 가능 여부와 메모리 한도를 확인한 뒤 구성을 확정합니다. 아직 이 조합으로 원격 기능 검증을 완료했다는 의미는 아닙니다.

## 배포 전 준비와 확인

1. GitHub의 최신 코드와 전체 테스트 결과를 확인합니다.
2. Render 계정과 Elastic Cloud 체험 이용 가능 여부를 확인합니다. 카드 등록이 요구되는 흐름은 사용하지 않습니다.
3. [Render 배포 설정](render-deployment.md)의 소스 빌드용 Dockerfile과 외부 DB·검색 연결 설정을 사용합니다. 기존 `Dockerfile`은 로컬에서 만든 JAR을 복사하는 배포 방식이므로 저장소 자동 빌드에는 `Dockerfile.render`를 지정합니다.
4. 웹 앱의 제한된 메모리에서 시작·조회가 가능한지 검증합니다. 테스트가 통과하기 전에는 배포 준비 완료로 기록하지 않습니다.
5. 시연 전에 무료 서비스를 생성해 사전 검증을 마칩니다. Elastic 체험 만료일과 Render DB 만료일이 12월 26일 이후인지 콘솔에서 확인합니다. 시연 당일 처음 배포하는 일정으로 잡지 않습니다.
6. 별도 제출용 계정과 시연 데이터를 준비하고 외부 HTTPS에서 로그인, 역할, 상품, 입출고, 조건별 이력·CSV, 검색과 대시보드를 대조합니다.
7. 실제 외부 주소와 검증 결과를 README와 포트폴리오에 반영한 뒤 [최종 포트폴리오 완료 기준](portfolio-finalization.md)을 확인합니다. 시연 전에 미리 접속해 기동을 마치고 로컬 실행도 준비해 둡니다.

무료 웹 서비스의 절전, 사용 한도와 제공자의 서비스 제한을 받습니다. 무중단 운영이나 즉시 응답을 보장하는 구성은 아닙니다. 제출 기간 중에도 실제 주소와 잔여 무료 기간을 확인해야 합니다.

## 기존 임시 HTTPS 구성과의 차이

[기존 발표용 실행](demo-deployment.md)은 사용자 PC의 Docker와 SSH 터널을 사용합니다. 이 PC를 끄면 외부 접속이 끊기므로 이번의 PC 독립적인 운영 요구를 대신하지 못합니다. 과거 공개 HTTPS 20항목 검증은 2026-12-04 당시 환경의 기록입니다.

## 2026-12-16 무료 이용 조건 재확인

- Render 공식 첫 배포 안내는 결제가 필요 없다고 명시합니다. 무료 웹 앱과 무료 PostgreSQL을 선택하며, 기존 계정의 사용량·무료 DB 보유 여부와 실제 가입 화면의 추가 요구 사항은 별도로 확인합니다.
- Elastic 공식 가입 안내에 따르면 **조직을 생성할 때 14일 체험이 시작**됩니다. 가입을 단순 사전 준비로 간주하지 않습니다. 처음 이용하는 계정으로 12월 16일 시작하면 통상 12월 30일경까지지만, 제출 기간 충족 여부는 콘솔에 표시된 실제 만료일로 확정합니다.
- 카드 없는 Elastic 체험은 공식 안내로 확인했습니다. 기존 체험이 끝난 계정의 재이용 가능 여부까지 보장하지 않습니다.
- Render 무료 웹은 15분 미접속 시 절전하므로 외부 주소를 유지해도 계속 실행되는 서버와는 다릅니다. 월 750시간과 대역폭·빌드 한도의 적용을 받으며 무료 DB는 생성 후 30일에 만료됩니다.
- 실제 계정 확인: Render 공개 Git 저장소 연결, 웹 Free($0/월), Singapore, `Dockerfile.render`, `/api/ready`, Auto-Deploy Off로 최초 배포를 완료했습니다. 공개 주소는 `https://stockflow-jycj.onrender.com/`, 실행 소스 커밋은 `91dce69`입니다. 카드 입력은 요구되지 않았습니다.
- Render `stockflow-db`는 Singapore, PostgreSQL 17, Free, 1GB, 합계 $0로 생성했습니다. 콘솔 만료일은 **2027-01-15**, 상태는 **Available**, 실제 버전은 **17.12**입니다. 카드 입력 없이 생성했으며 배포 후 앱의 내부 DB 연결·회원 저장·조회도 검증했습니다. 리전 변경 시 DB 요금제가 유료 기본값으로 돌아가므로 생성 직전에 Free와 합계 $0를 재확인했습니다.
- DB 외부 접근 차단은 자동 승인 검토에서 처음 거절되어 미저장 변경을 취소했습니다. 이후 홈페이지 접속과 DB 직접 접속의 차이를 설명하고 사용자에게 명시적으로 승인을 받아 저장했습니다. 새로고침 후 **허용 외부 IP 0개**, **All internet traffic is blocked**, 외부 연결 URL 사용 불가를 확인했습니다. 콘솔 IP 검증기에 예시 주소 `203.0.113.10`을 입력했을 때 차단으로 판정됐습니다. 이후 같은 Singapore의 웹 앱에서 내부 연결·DB 쿼리가 성공하고 외부 차단 설정도 유지되는 것을 확인했습니다. 별도의 외부 TCP 접속 차단 실측은 수행하지 않았습니다.
- Elastic 콘솔에서 **14 days left**를 확인했습니다. 기존 `My Elasticsearch project`는 GCP US Central 1의 Serverless로 그대로 두고, 별도 Hosted `stockflow-search`를 GCP Singapore에 생성했습니다. 서버 9.5.8에 앱 JAR의 Java 클라이언트 9.4.8로 연결해 14항목을 통과했고 콘솔 Healthy를 재확인했습니다. [상세 결과](elastic-cloud-deployment.md)를 참고합니다. 정확한 체험 종료 시각과 전체 Spring 앱 연결은 후속 단계에서 확인합니다.
- 이미 생성 요청한 DB가 있으므로 기존 Blueprint를 그대로 새로 적용해 중복 DB를 만들지 않습니다. 실제 DB 속성을 사용해 웹 앱을 연결하거나 기존 리소스 관리 방식을 먼저 정리합니다.
- 외부 HTTPS 검사 23항목을 통과했고 브라우저 로그인 화면과 Render Live 상태를 대조했습니다. DB 내부 연결과 Flyway 1건 성공을 로그로 확인했습니다. 새 외부 DB는 검사용 일반 회원 1개, 상품·이력 0건입니다. 관리자의 상품 등록·입출고·이력 CSV 등 전체 흐름은 시연 데이터를 준비한 뒤 검증합니다.

## 근거

2026-12-16 공식 안내를 재확인했습니다. 실제 생성 시점의 무료 조건과 계정 화면을 다시 확인합니다.

- [Render 무료 플랜](https://render.com/docs/free)
- [Render 첫 배포 안내](https://render.com/docs/your-first-deploy)
- [Elastic 카드 없는 14일 체험](https://www.elastic.co/cloud/activate-trial)
- [Elastic 가입과 조직 생성 시 체험 시작](https://www.elastic.co/docs/deploy-manage/deploy/elastic-cloud/create-an-organization)
- [Elastic 체험 기간과 요금 FAQ](https://www.elastic.co/pricing/faq)
