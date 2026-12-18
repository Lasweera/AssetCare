package com.assetcare.common;

import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/** Error messages in the language the app asks for. */
@RestControllerAdvice
class ProblemTranslation implements ResponseBodyAdvice<Object> {
    private final Translator translator;

    ProblemTranslation(Translator translator) {
        this.translator = translator;
    }

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converter) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType contentType,
            Class<? extends HttpMessageConverter<?>> converter, ServerHttpRequest request,
            ServerHttpResponse response) {
        if (body instanceof ProblemDetail problem) {
            var language = request.getHeaders().getFirst("Accept-Language");
            problem.setDetail(translator.translate(language, problem.getDetail()));
        }
        return body;
    }
}
