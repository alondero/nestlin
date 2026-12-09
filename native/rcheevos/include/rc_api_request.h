#ifndef RC_API_REQUEST_H
#define RC_API_REQUEST_H

#include "rc_error.h"
#include "rc_util.h"

#include <stddef.h>

RC_BEGIN_C_DECLS

typedef struct rc_api_host_t {
  const char* host;
  const char* media_host;
}
rc_api_host_t;

typedef struct rc_api_request_t {
  const char* url;
  const char* post_data;
  const char* content_type;

  rc_buffer_t buffer;
}
rc_api_request_t;

typedef struct rc_api_response_t {
  int succeeded;
  const char* error_message;
  const char* error_code;

  rc_buffer_t buffer;
}
rc_api_response_t;

RC_EXPORT void RC_CCONV rc_api_destroy_request(rc_api_request_t* request);

RC_EXPORT void RC_CCONV rc_api_set_host(const char* hostname);
RC_EXPORT void RC_CCONV rc_api_set_image_host(const char* hostname);

typedef struct rc_api_server_response_t {
  const char* body;
  size_t body_length;
  int http_status_code;
} rc_api_server_response_t;

enum {
  RC_API_SERVER_RESPONSE_CLIENT_ERROR = -1,
  RC_API_SERVER_RESPONSE_RETRYABLE_CLIENT_ERROR = -2
};

RC_END_C_DECLS

#endif
