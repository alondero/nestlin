#ifndef RC_API_USER_H
#define RC_API_USER_H

#include "rc_api_request.h"

#include <stdint.h>
#include <time.h>

RC_BEGIN_C_DECLS


typedef struct rc_api_login_request_t {
  const char* username;
  const char* api_token;
  const char* password;
}
rc_api_login_request_t;

typedef struct rc_api_login_response_t {
  const char* username;
  const char* api_token;
  uint32_t score;
  uint32_t score_softcore;
  uint32_t num_unread_messages;
  const char* display_name;
  const char* avatar_url;
  time_t avatar_last_updated;

  rc_api_response_t response;
}
rc_api_login_response_t;

RC_EXPORT int RC_CCONV rc_api_init_login_request(rc_api_request_t* request, const rc_api_login_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_login_request_hosted(rc_api_request_t* request, const rc_api_login_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_login_response(rc_api_login_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_login_server_response(rc_api_login_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_login_response(rc_api_login_response_t* response);


typedef struct rc_api_start_session_request_t {
  const char* username;
  const char* api_token;
  uint32_t game_id;
  const char* game_hash;
  uint32_t hardcore;
}
rc_api_start_session_request_t;

typedef struct rc_api_unlock_entry_t {
  uint32_t achievement_id;
  time_t when;
}
rc_api_unlock_entry_t;

typedef struct rc_api_start_session_response_t {
  rc_api_unlock_entry_t* hardcore_unlocks;
  rc_api_unlock_entry_t* unlocks;

  uint32_t num_hardcore_unlocks;
  uint32_t num_unlocks;

  time_t server_now;

  rc_api_response_t response;
}
rc_api_start_session_response_t;

RC_EXPORT int RC_CCONV rc_api_init_start_session_request(rc_api_request_t* request, const rc_api_start_session_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_start_session_request_hosted(rc_api_request_t* request, const rc_api_start_session_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_start_session_response(rc_api_start_session_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_start_session_server_response(rc_api_start_session_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_start_session_response(rc_api_start_session_response_t* response);


typedef struct rc_api_fetch_user_unlocks_request_t {
  const char* username;
  const char* api_token;
  uint32_t game_id;
  uint32_t hardcore;
}
rc_api_fetch_user_unlocks_request_t;

typedef struct rc_api_fetch_user_unlocks_response_t {
  uint32_t* achievement_ids;
  uint32_t num_achievement_ids;

  rc_api_response_t response;
}
rc_api_fetch_user_unlocks_response_t;

RC_EXPORT int RC_CCONV rc_api_init_fetch_user_unlocks_request(rc_api_request_t* request, const rc_api_fetch_user_unlocks_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_fetch_user_unlocks_request_hosted(rc_api_request_t* request, const rc_api_fetch_user_unlocks_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_fetch_user_unlocks_response(rc_api_fetch_user_unlocks_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_fetch_user_unlocks_server_response(rc_api_fetch_user_unlocks_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_fetch_user_unlocks_response(rc_api_fetch_user_unlocks_response_t* response);


typedef struct rc_api_fetch_followed_users_request_t {
  const char* username;
  const char* api_token;
}
rc_api_fetch_followed_users_request_t;

typedef struct rc_api_followed_user_activity_t {
  const char* context;
  const char* context_image_url;
  const char* description;
  time_t when;
  uint32_t context_id;
}
rc_api_followed_user_activity_t;

typedef struct rc_api_followed_user_t {
  const char* display_name;
  const char* avatar_url;
  time_t avatar_last_updated;
  rc_api_followed_user_activity_t recent_activity;
  uint32_t score;
}
rc_api_followed_user_t;

typedef struct rc_api_fetch_followed_users_response_t {
  rc_api_followed_user_t* users;
  uint32_t num_users;

  rc_api_response_t response;
}
rc_api_fetch_followed_users_response_t;

RC_EXPORT int RC_CCONV rc_api_init_fetch_followed_users_request(rc_api_request_t* request, const rc_api_fetch_followed_users_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_fetch_followed_users_request_hosted(rc_api_request_t* request, const rc_api_fetch_followed_users_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_fetch_followed_users_server_response(rc_api_fetch_followed_users_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_fetch_followed_users_response(rc_api_fetch_followed_users_response_t* response);


typedef struct rc_api_fetch_all_user_progress_request_t {
  const char* username;
  const char* api_token;
  uint32_t console_id;
} rc_api_fetch_all_user_progress_request_t;

typedef struct rc_api_all_user_progress_entry_t {
  uint32_t game_id;
  uint32_t num_achievements;
  uint32_t num_unlocked_achievements;
  uint32_t num_unlocked_achievements_hardcore;
} rc_api_all_user_progress_entry_t;

typedef struct rc_api_fetch_all_user_progress_response_t {
  rc_api_all_user_progress_entry_t* entries;
  uint32_t num_entries;

  rc_api_response_t response;
} rc_api_fetch_all_user_progress_response_t;

RC_EXPORT int RC_CCONV rc_api_init_fetch_all_user_progress_request(rc_api_request_t* request, const rc_api_fetch_all_user_progress_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_fetch_all_user_progress_request_hosted(rc_api_request_t* request, const rc_api_fetch_all_user_progress_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_fetch_all_user_progress_server_response(rc_api_fetch_all_user_progress_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_fetch_all_user_progress_response(rc_api_fetch_all_user_progress_response_t* response);

RC_END_C_DECLS

#endif
