package vn.dungdebilua.api;

import org.springframework.http.HttpStatus;

/** Lỗi có chủ đích trả về client: mã HTTP, mã lỗi cho code phía frontend, và câu thông báo cho người chơi. */
public class ApiException extends RuntimeException {

	private final HttpStatus status;
	private final String code;

	public ApiException(HttpStatus status, String code, String message) {
		super(message);
		this.status = status;
		this.code = code;
	}

	public HttpStatus status() {
		return status;
	}

	public String code() {
		return code;
	}
}
