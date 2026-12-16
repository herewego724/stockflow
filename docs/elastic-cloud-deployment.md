# Elastic Hosted 무료 체험 준비와 검증

## 2026-12-16 생성 결과

- 배포 이름: `stockflow-search`
- 모델: Elastic Cloud **Hosted**. 기존 Serverless 프로젝트를 변환하거나 삭제하지 않았습니다.
- 클라우드·리전: Google Cloud, Singapore (`asia-southeast1`)
- Elasticsearch: **9.5.8**. 로컬 9.4.8은 생성 화면 목록에 없어 제공되는 9.x 버전을 선택했습니다.
- 데이터 노드: 4GB RAM, 180GB 스토리지씩 2개 가용 영역. 관리용 tiebreaker와 Kibana 포함. 자동 확장, ML 및 Integrations Server는 사용하지 않습니다.
- 생성 후 콘솔 상태: **Healthy**. 실제 클러스터 API 상태: **green**, 데이터 노드 2개, 미할당 샤드 0개.
- 체험 표시: **Trial - 14 days left**, 카드 입력·유료 구독 전환 없이 생성했습니다. 조직 체험은 Hosted 생성으로 다시 시작되지 않습니다. 정확한 종료 시각은 별도 확인하며 제출 마지막 날인 12월 26일까지 잔여 기간을 확인합니다.

이것은 14일 체험이며 영구 무료 Elasticsearch가 아닙니다. 구성 요약의 시간당 가격은 유료 이용 시의 참고 가격입니다. 카드·결제 정보를 추가하거나 Subscribe를 누르지 않았습니다. 공식 안내상 구독할 때 과금이 시작되고, 구독하지 않은 체험은 만료 후 정지됩니다.

## 초기 자격 정보

생성 화면에서 한 번 제공하는 관리자 자격 정보 CSV를 사용자의 Downloads에 내려받아 파일 존재와 형식(1행, `username`·`password`)을 확인했습니다. 비밀번호·CSV는 GitHub, 테스트 결과 JSON, 포트폴리오에 포함하지 않습니다. 초기 자격 정보를 재발급하거나 공개하지 않았습니다.

Render 앱 연결에는 Elasticsearch HTTPS 엔드포인트와 해당 `elastic` 비밀번호를 Render의 비밀 환경 변수로 설정했습니다. Kibana URL·Cloud ID는 앱의 Elasticsearch URI를 대신하지 않습니다. 후속 [웹 앱 배포 검사](render-deployment.md)에서 실제 Spring 앱의 검색 API 200 응답을 확인했습니다. 상품을 준비하기 전이므로 결과는 0건입니다.

## 원격 검사 결과

앱의 기존 JAR에서 실제 라이브러리 `elasticsearch-java-9.4.8`와 `elasticsearch-rest5-client-9.4.8`을 사용했습니다. Java 21에서 별도 임시 인덱스와 실제 앱의 `src/main/resources/search/products-index.json`으로 원격 HTTPS를 검사했습니다. 인증서 검증을 끄지 않았습니다.

| 검사 | 결과 |
| --- | --- |
| HTTPS 인증서 검증과 비로그인 요청 401 거절 | 통과 |
| Java 클라이언트 기본 인증과 서버 9.5.8 응답 | 통과 |
| green, 데이터 노드 2개, 미할당 샤드 0개 | 통과 |
| 앱 매핑·edge-ngram 분석기로 임시 인덱스 생성 | 통과 |
| bulk API의 external 버전 2 등록 | 통과 |
| 오래된 버전 1의 409 충돌 및 오류 유형 | 통과 |
| 같은 버전 2 재전송의 409 충돌 및 오류 유형 | 통과 |
| 최신 버전 3 갱신 | 통과 |
| refresh 성공 | 통과 |
| 한글 AND multi-match·접두어 검색과 상품 ID 대조 | 통과 |
| 갱신 전 이름의 검색 결과 0건 | 통과 |
| 저장된 최신 이름과 버전 3 대조 | 통과 |
| 이번 검사에서 생성한 임시 인덱스만 삭제 | 통과 |
| 임시 인덱스가 존재하지 않음을 확인 | 통과 |

**14항목 통과**입니다. 기존 전체 Java 테스트 265건에 더하지 않습니다. 전체 Spring 앱·DB·Outbox·화면까지 연결한 검사는 다음 Render 배포 단계에서 수행합니다. 운영 인덱스 `stockflow-products-v2`는 이번 검사에서 생성·변경하지 않았습니다.

실행 코드와 비밀 없는 결과는 로컬 `build/elastic-hosted-check/`에 있으며 Git에서 제외됩니다. `result.json`은 성공 결과이고 `connection-failure.json`은 최초 실패 기록입니다. 초기 실행에서는 검사 프로세스의 외부 연결이 `ConnectException`으로 실패해 0항목만 실행됐고, 네트워크 실행을 허용한 뒤 동일 검사가 통과했습니다. 이 첫 실패를 앱의 검색 오류로 분류하지 않습니다.

원격 검사 후 콘솔에서 **Your deployment is ready**와 배포 전체 **Healthy** 상태를 다시 확인했습니다. 생성 직후 초기화 중 표시와 최종 상태를 구분합니다.

## 근거

- [Elastic 체험 범위·한도와 만료](https://www.elastic.co/docs/deploy-manage/deploy/elastic-cloud/create-an-organization)
- [카드 없는 14일 체험](https://www.elastic.co/cloud/activate-trial)
- [Java 클라이언트의 동일 메이저 상위 마이너 호환 정책](https://www.elastic.co/docs/reference/elasticsearch/clients/java#elasticsearch-server-compatibility-policy)

호환 정책만으로 통과 판정하지 않고 위의 실제 원격 검사를 함께 수행했습니다.
