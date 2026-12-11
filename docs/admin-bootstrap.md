# 초기 관리자 계정 설정

초기 관리자 생성은 기본으로 꺼져 있습니다. 일반 회원가입은 항상 `USER`로 가입됩니다.
관리자 계정을 처음 준비할 때만 아래 설정을 활성화합니다.

## IntelliJ에서 실행

1. **Run → Edit Configurations**에서 StockflowApplication 실행 설정을 선택합니다.
2. 활성 프로필을 `local`로 설정합니다. 프로필 입력칸이 없으면 환경변수에 `SPRING_PROFILES_ACTIVE=local`을 추가합니다.
3. **Environment variables**에 아래 값을 각각 등록합니다. 항목이 없으면 **Modify options → Environment variables**를 켭니다.

| 환경변수 | 입력할 값 |
| --- | --- |
| `STOCKFLOW_BOOTSTRAP_ADMIN_ENABLED` | `true` |
| `STOCKFLOW_BOOTSTRAP_ADMIN_EMAIL` | 관리자로 사용할 본인 이메일 |
| `STOCKFLOW_BOOTSTRAP_ADMIN_PASSWORD` | 직접 정한 비밀번호 |
| `STOCKFLOW_BOOTSTRAP_ADMIN_NAME` | 표시 이름, 생략하면 `초기 관리자` |

비밀번호는 12~64자이면서 UTF-8 기준 72바이트 이하여야 합니다.
비밀번호는 앞뒤 공백을 포함한 입력값 그대로 사용합니다.
비밀번호를 소스 코드나 공유하는 실행 설정에 기록하지 않습니다.

4. Docker Desktop을 켜고, 프로젝트 터미널에서 `docker compose up -d --wait`로 로컬 PostgreSQL과 Elasticsearch를 실행합니다.
5. 애플리케이션을 실행합니다. 새 이메일이면 비밀번호를 해시로 저장하고 `ADMIN` 계정을 생성합니다.
6. 생성 후 `STOCKFLOW_BOOTSTRAP_ADMIN_ENABLED`를 `false`로 바꾸고 비밀번호 환경변수를 제거합니다.
   다음 실행부터는 저장된 관리자 계정으로 로그인합니다.

## 재실행과 오류 처리

- 동일 이메일의 관리자가 있으면 계정, 이름, 비밀번호를 유지합니다. 이 기능으로 비밀번호를 재설정하지 않습니다.
- 동일 이메일의 일반 회원이 있으면 오류로 실행을 중단합니다. 기존 회원을 관리자로 바꾸지 않으며, 다른 이메일을 설정해야 합니다.
- 활성화한 상태에서 이메일·비밀번호가 없거나 형식이 잘못되면 오류로 실행을 중단합니다.
- 설정값을 고친 뒤 다시 실행합니다. 오류 메시지에는 입력한 비밀번호를 포함하지 않습니다.
- 관리자 생성은 애플리케이션 시작 시 실행됩니다. 관리자 생성용 HTTP API는 제공하지 않습니다.

## 로그인 확인

`GET /api/auth/csrf`로 세션 쿠키와 CSRF 토큰을 받습니다.
동일 쿠키를 유지하며 `POST /api/auth/login`에 폼 형식의 `email`, `password`와 CSRF 헤더를 보냅니다.
성공 응답은 `204`입니다. 로그인 후 CSRF 토큰을 다시 받아 상품 등록 요청에 사용합니다.

테스트는 별도의 PostgreSQL 컨테이너와 테스트용 계정을 사용하며, 로컬 데이터베이스에 실제 관리자 계정을 만들지 않습니다.
