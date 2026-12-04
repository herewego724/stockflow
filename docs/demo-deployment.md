# 기말 과제 발표용 실행

이 구성은 이 컴퓨터에서 앱·PostgreSQL·Elasticsearch를 실행하고 임시 HTTPS 주소로 공개한다. 상시 클라우드 서버나 별도 도메인은 필요하지 않다. 발표 중에는 컴퓨터·Docker Desktop·네트워크 연결을 유지한다. 절전 모드에서도 접속이 끊길 수 있다.

## 준비와 시작

Windows에서 Java 21, Docker Desktop, PowerShell 7, OpenSSH 클라이언트가 필요하다. 프로젝트 폴더에서 PowerShell 7 터미널을 연다.

```powershell
# 처음 실행하거나 코드를 변경한 뒤
.\gradlew.bat test bootJar
.\deploy\Start-Demo.ps1 -Share
```

첫 시작은 이미지 다운로드와 검색 서버 준비 때문에 시간이 걸릴 수 있다. `PublicUrl`에 표시된 `https://…app.lhr.life` 주소로 접속한다. 주소는 `build/deployment/current-url.txt`에도 저장된다. 발표 직전에 다시 실행하여 최신 주소를 확인한다. 최초 실행 후 앱을 다시 시작해도 발표용 데이터는 Docker 볼륨에 남는다. 기존 `stockflow-local` 개발 데이터와는 별도다.

관리자 이메일과 무작위 비밀번호는 이 컴퓨터의 `deploy/.demo-admin.json`에서 확인한다. 관리자 초기 생성 설정은 생성 성공 뒤 자동으로 비활성화한다. 일반 회원은 홈페이지에서 회원가입할 수 있다.

`deploy/.env.demo`, `deploy/.demo-admin.json`, `build/`의 주소·로그·백업은 GitHub 업로드 대상에서 제외한다. 저장소에는 빈 값으로 된 배포 설정 예시만 포함한다.

## 공개 환경 검증

```powershell
.\deploy\Test-Demo.ps1
```

이 명령은 공개 HTTPS 주소에서 관리자 로그인, 보안 세션 쿠키, 상품 3개 등록·수정, 입출고, 재고 부족 거절, CSRF 거절, 자동 검색 반영, 이력·대시보드 대조, 일반 회원 가입·권한·로그아웃을 검증한다. 실행할 때마다 발표 DB에 테스트 상품 3개와 일반 회원 1명이 추가된다. 결과는 `build/deployment/public-smoke-result.json`에 저장한다. 사용자 비밀번호는 결과 파일에 기록하지 않는다.

브라우저에서는 관리자 로그인 → 상품 등록 → 상품 상세 → 입출고 → 검색 → 대시보드 순서로 확인한다. 일반 회원으로도 로그인하여 조회는 가능하고 관리 기능은 표시되지 않는지 확인한다.

## 종료와 백업

```powershell
.\deploy\Backup-Demo.ps1
.\deploy\Stop-Demo.ps1
```

백업은 `build/demo-backups/`에 PostgreSQL 사용자 정의 형식으로 저장한다. 회원·상품·입출고·검색 작업을 포함하며 백업 파일도 공개하지 않는다. 검색 인덱스는 원본 DB를 기준으로 관리자 동기화 API로 다시 만들 수 있다.

종료 명령은 발표용 SSH 연결과 `stockflow-demo` 컨테이너만 종료하며 데이터 볼륨은 삭제하지 않는다. 기존 개발용 컨테이너는 그대로 유지한다. 다음 발표 때 `Start-Demo.ps1 -Share`를 다시 실행한다.

## 임시 주소 특성

기본 연결은 localhost.run의 무료 SSH 터널이다. 서버 키 지문을 공식 문서와 대조하고, 개인 SSH 키를 전송하지 않는 `nokey` 방식을 사용한다. 무료 주소는 주기적으로 변경되고 대역폭이 공유되므로, 장기 제출 링크 대신 발표 당일 접속 주소로 사용한다. 고정된 코드 확인 링크는 GitHub 저장소다.

Cloudflare Quick Tunnel도 선택할 수 있다.

```powershell
.\deploy\Start-Demo.ps1 -Share -TunnelProvider Cloudflare
```

실제 준비 과정에서 Cloudflare 주소 발급이 `429`로 거절되어 localhost.run 연결을 사용했다. `429`는 앱의 입출고·검색 오류가 아니라 주소 발급 서비스의 제한이다. 새 주소 발급 실패를 성공으로 표시하지 않으며, 이전 실행 로그의 주소를 새 주소로 오인하지 않도록 실행 시각 이후 로그만 확인한다.

참고: [localhost.run 무료 접속](https://localhost.run/docs/free-tier), [서버 키 확인](https://localhost.run/docs/security), [Cloudflare Quick Tunnel](https://developers.cloudflare.com/tunnel/get-started/quick-tunnels/).

## 최종 검증 기록

2026-12-04 전체 자동 테스트 241건이 통과했고 실패·오류·건너뜀은 0건이었다. 공개 HTTPS 주소에서 `Test-Demo.ps1`의 기능 검증 20개도 통과했다. 실제 서버가 발급한 세션 쿠키의 Secure·HttpOnly·SameSite 속성까지 확인했다.

PostgreSQL 백업을 별도로 만든 검증 DB에 복원해 회원·상품·이력 건수와 재고 합계·스키마 이력을 대조했다. 발표 컨테이너 전체를 종료하고 시작한 뒤에도 같은 값이 유지됐고 새 HTTPS 주소로 접속했다. 기존 개발용 DB·검색 서버는 그대로 유지됐다.

브라우저에서도 회원가입·로그인, 상품 등록·수정, 입고·출고, 검색, 대시보드, 일반 회원의 관리 기능 숨김, 로그아웃을 확인했다. 새 상품의 재고는 등록 8개 → 입고 후 12개 → 출고 후 10개로 일치했다. 최종 집계는 상품 7종·품절 2종·재고 45개였다. 390px·320px에서도 가로 넘침이 없었다. 화면 증거는 로컬 `build/ui-review/deployed-dashboard-desktop.jpg`, `deployed-dashboard-mobile.jpg`에 저장했다.

느린 초기 화면 로딩 중 검색창에 먼저 입력할 수 있는 구간을 발견했다. HTML의 검색 입력·버튼을 처음에는 비활성화하고 기존 준비 완료 처리에서 활성화하도록 보완했다. API 검증 도구가 요청 헤더를 재사용하는 문제도 확인하여 CSRF 누락 검증은 쿠키만 복사한 별도 세션으로 분리했다. 헤더를 실제로 제외한 요청은 403으로 거절됐다. 애플리케이션의 CSRF 우회가 발생한 사례는 아니다.

초기 화면 보완 뒤 페이지 접근 테스트 23건과 실행 JAR 생성을 다시 확인했고 모두 통과했다. 프록시 재시작 직후에는 준비 상태를 확인한 뒤 공개 주소를 반환하도록 실행 절차도 보완했다.

공개 연결 재실행에서는 PowerShell의 JSON 날짜 자동 변환으로 문자열 비교가 실패하는 문제를 발견했다. 같은 날짜를 문자열과 날짜 객체로 비교해 기존 SSH 프로세스를 인식하지 못했고, 종료 시에도 연결이 남았다. 양쪽을 UTC 날짜로 비교하도록 시작·종료 스크립트를 수정했다. 이번 작업에서 생성한 중복 연결만 정리한 뒤, 반복 시작 시 같은 프로세스·주소를 재사용하고 종료 후 해당 프로젝트의 SSH 연결이 0개가 되는 것을 다시 확인했다.

터널의 프로토콜 헤더 전달도 명시적으로 활성화했다. HTTPS 접속은 200, 일반 HTTP 접속은 같은 주소의 HTTPS로 308 이동하는 것을 실제 공개 주소에서 확인했다.
