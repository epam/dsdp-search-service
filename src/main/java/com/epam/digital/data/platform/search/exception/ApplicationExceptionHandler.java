/*
 * Copyright 2025 EPAM Systems.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.epam.digital.data.platform.search.exception;

import com.epam.digital.data.platform.search.service.TraceService;
import com.epam.digital.data.platform.starter.errorhandling.BaseRestExceptionHandler;
import com.epam.digital.data.platform.starter.errorhandling.dto.SystemErrorDto;
import com.epam.digital.data.platform.starter.errorhandling.dto.ValidationErrorDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import java.util.Arrays;

@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class ApplicationExceptionHandler extends BaseRestExceptionHandler {

  private static final String BAD_REQUEST_EXCEPTION = "Bad request exception";
  private static final String PROXY_EXCEPTION = "Proxy exception";

  private final TraceService traceService;

  @Override
  protected ResponseEntity<Object> handleHandlerMethodValidationException(
      HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    log.warn(BAD_REQUEST_EXCEPTION, ex);
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(ValidationErrorDto.builder()
            .traceId(traceService.getRequestId())
            .code(String.valueOf(HttpStatus.BAD_REQUEST))
            .message(Arrays.toString(ex.getDetailMessageArguments()))
            .messageKey(BAD_REQUEST_EXCEPTION)
            .build());
  }

  @ExceptionHandler(ProxyException.class)
  public ResponseEntity<SystemErrorDto> handleProxyException(
      ProxyException exception) {
    log.error(PROXY_EXCEPTION, exception);
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(SystemErrorDto.builder()
            .traceId(traceService.getRequestId())
            .code(String.valueOf(HttpStatus.INTERNAL_SERVER_ERROR))
            .message(PROXY_EXCEPTION)
            .messageKey(PROXY_EXCEPTION)
            .build());
  }

  @ExceptionHandler(RequestValidationException.class)
  public ResponseEntity<SystemErrorDto> handleRequestValidationException(
      RequestValidationException exception) {
    log.warn(BAD_REQUEST_EXCEPTION, exception);
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(SystemErrorDto.builder()
            .traceId(traceService.getRequestId())
            .code(String.valueOf(HttpStatus.BAD_REQUEST))
            .message(exception.getMessage())
            .messageKey(BAD_REQUEST_EXCEPTION)
            .build());
  }

  @ExceptionHandler(ReindexInProgressException.class)
  public ResponseEntity<SystemErrorDto> handleReindexInProgressException(
      ReindexInProgressException exception) {
    log.warn("Reindex in progress", exception);
    return ResponseEntity.status(HttpStatus.CONFLICT)
        .body(SystemErrorDto.builder()
            .traceId(traceService.getRequestId())
            .code(String.valueOf(HttpStatus.CONFLICT))
            .message(exception.getMessage())
            .messageKey(ReindexInProgressException.MESSAGE_KEY)
            .build());
  }

}
