/** The same rule as the server's PasswordPolicy. */
export const PASSWORD = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z0-9])(?!.*(.)\1{3,}).{10,72}$/;
export const PASSWORD_RULE = "10자 이상으로 영문 대문자와 소문자, 숫자, 특수문자를 모두 넣어 주세요.";
export const PASSWORD_ERROR = "비밀번호 조건을 확인해 주세요. 같은 글자를 네 번 이상 이어서 쓸 수도 없습니다.";
