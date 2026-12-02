# seomeoki-backend

써머키 백엔드. Java 21, Spring Boot 4.2, PostgreSQL

## 로컬 실행

1. `docker-compose up -d`로 PostgreSQL과 이미지 저장소를 띄운다
2. JDK 21로 실행한다

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./gradlew bootRun
```

API 문서와 호출 화면은 http://localhost:8080/swagger-ui/index.html 이다. prod 프로파일에서는 꺼진다.

## 소셜 로그인 키

키는 저장소에 올리지 않는다. 둘 중 한 곳에 넣는다.

- `src/main/resources/application-local.yml`. `application-local.yml.example`을 복사해 주석을 풀고 값을 넣는다. 이 파일은 .gitignore에 있다
- 환경 변수 `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `KAKAO_CLIENT_ID`, `KAKAO_CLIENT_SECRET`, `NAVER_CLIENT_ID`, `NAVER_CLIENT_SECRET`

키가 없으면 가짜 기본값으로 앱은 뜨지만 실제 로그인은 실패한다.

### 제공자 콘솔에 등록할 리디렉션 주소

프론트엔드 개발 서버(5173)를 거쳐 로그인할 때와 백엔드(8080)에서 바로 로그인할 때 주소가 다르므로 둘 다 등록한다.

| 제공자 | 리디렉션 주소 |
| --- | --- |
| 구글 | http://localhost:5173/api/v1/auth/oauth2/code/google |
| 구글 | http://localhost:8080/api/v1/auth/oauth2/code/google |
| 카카오 | http://localhost:5173/api/v1/auth/oauth2/code/kakao |
| 카카오 | http://localhost:8080/api/v1/auth/oauth2/code/kakao |
| 네이버 | http://localhost:5173/api/v1/auth/oauth2/code/naver |
| 네이버 | http://localhost:8080/api/v1/auth/oauth2/code/naver |

- 구글은 Google Cloud 콘솔의 OAuth 클라이언트 ID(웹 애플리케이션)에서 승인된 리디렉션 URI로 넣는다
- 카카오는 카카오 디벨로퍼스의 카카오 로그인에서 Redirect URI로 넣고, 카카오 로그인 활성화와 Client Secret 사용을 켠다. 서버는 제공자 회원 번호만 쓰므로 추가 동의 항목은 필요 없다
- 네이버는 네이버 개발자센터의 애플리케이션 API 설정에서 네이버 로그인 Callback URL에 추가한다. 회원 구분에는 네이버가 발급한 서비스별 이용자 식별자를 사용한다
- 운영에서는 사용자가 로그인을 시작하는 프론트엔드 주소 `https://seomeoki-frontend.vercel.app`에 같은 콜백 경로를 등록한다

## 테스트

Testcontainers를 쓰므로 Docker가 필요하다. Colima를 쓰면 아래처럼 소켓을 지정한다.

```bash
DOCKER_HOST=unix://$HOME/.colima/default/docker.sock TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock TESTCONTAINERS_RYUK_DISABLED=true ./gradlew build
```
