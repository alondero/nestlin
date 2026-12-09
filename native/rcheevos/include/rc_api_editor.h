#ifndef RC_API_EDITOR_H
#define RC_API_EDITOR_H

#include "rc_api_request.h"

#include <stdint.h>

RC_BEGIN_C_DECLS


typedef struct rc_api_fetch_code_notes_request_t {
  uint32_t game_id;
}
rc_api_fetch_code_notes_request_t;

typedef struct rc_api_code_note_t {
  uint32_t address;
  const char* author;
  const char* note;
} rc_api_code_note_t;

typedef struct rc_api_fetch_code_notes_response_t {
  rc_api_code_note_t* notes;
  uint32_t num_notes;

  rc_api_response_t response;
}
rc_api_fetch_code_notes_response_t;

RC_EXPORT int RC_CCONV rc_api_init_fetch_code_notes_request(rc_api_request_t* request, const rc_api_fetch_code_notes_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_fetch_code_notes_request_hosted(rc_api_request_t* request, const rc_api_fetch_code_notes_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_fetch_code_notes_response(rc_api_fetch_code_notes_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_fetch_code_notes_server_response(rc_api_fetch_code_notes_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_fetch_code_notes_response(rc_api_fetch_code_notes_response_t* response);


typedef struct rc_api_update_code_note_request_t {
  const char* username;
  const char* api_token;
  uint32_t game_id;
  uint32_t address;
  const char* note;
}
rc_api_update_code_note_request_t;

typedef struct rc_api_update_code_note_response_t {
  rc_api_response_t response;
}
rc_api_update_code_note_response_t;

RC_EXPORT int RC_CCONV rc_api_init_update_code_note_request(rc_api_request_t* request, const rc_api_update_code_note_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_update_code_note_request_hosted(rc_api_request_t* request, const rc_api_update_code_note_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_update_code_note_response(rc_api_update_code_note_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_update_code_note_server_response(rc_api_update_code_note_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_update_code_note_response(rc_api_update_code_note_response_t* response);


typedef struct rc_api_update_code_note_entry_t {
  uint32_t address;
  const char* note;
}
rc_api_update_code_note_entry_t;

typedef struct rc_api_update_code_notes_request_t {
  const char* username;
  const char* api_token;
  uint32_t game_id;
  rc_api_update_code_note_entry_t* entries;
  uint32_t num_entries;
}
rc_api_update_code_notes_request_t;

typedef struct rc_api_update_code_notes_response_t {
  uint32_t* updated_addresses;
  uint32_t* access_denied_addresses;
  uint32_t num_updated_addresses;
  uint32_t num_access_denied_addresses;

  rc_api_response_t response;
}
rc_api_update_code_notes_response_t;

RC_EXPORT int RC_CCONV rc_api_init_update_code_notes_request_hosted(rc_api_request_t* request, const rc_api_update_code_notes_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_update_code_notes_server_response(rc_api_update_code_notes_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_update_code_notes_response(rc_api_update_code_notes_response_t* response);


typedef struct rc_api_update_achievement_request_t {
  const char* username;
  const char* api_token;
  uint32_t achievement_id;
  uint32_t game_id;
  const char* title;
  const char* description;
  const char* badge;
  const char* trigger;
  uint32_t points;
  uint32_t category;
  uint32_t type;
}
rc_api_update_achievement_request_t;

typedef struct rc_api_update_achievement_response_t {
  uint32_t achievement_id;

  rc_api_response_t response;
}
rc_api_update_achievement_response_t;

RC_EXPORT int RC_CCONV rc_api_init_update_achievement_request(rc_api_request_t* request, const rc_api_update_achievement_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_update_achievement_request_hosted(rc_api_request_t* request, const rc_api_update_achievement_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_update_achievement_response(rc_api_update_achievement_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_update_achievement_server_response(rc_api_update_achievement_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_update_achievement_response(rc_api_update_achievement_response_t* response);


typedef struct rc_api_update_leaderboard_request_t {
  const char* username;
  const char* api_token;
  uint32_t leaderboard_id;
  uint32_t game_id;
  const char* title;
  const char* description;
  const char* start_trigger;
  const char* submit_trigger;
  const char* cancel_trigger;
  const char* value_definition;
  const char* format;
  uint32_t lower_is_better;
}
rc_api_update_leaderboard_request_t;

typedef struct rc_api_update_leaderboard_response_t {
  uint32_t leaderboard_id;

  rc_api_response_t response;
}
rc_api_update_leaderboard_response_t;

RC_EXPORT int RC_CCONV rc_api_init_update_leaderboard_request(rc_api_request_t* request, const rc_api_update_leaderboard_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_update_leaderboard_request_hosted(rc_api_request_t* request, const rc_api_update_leaderboard_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_update_leaderboard_response(rc_api_update_leaderboard_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_update_leaderboard_server_response(rc_api_update_leaderboard_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_update_leaderboard_response(rc_api_update_leaderboard_response_t* response);


typedef struct rc_api_update_rich_presence_request_t {
  const char* username;
  const char* api_token;
  uint32_t game_id;
  const char* script;
}
rc_api_update_rich_presence_request_t;

typedef struct rc_api_update_rich_presence_response_t {
  rc_api_response_t response;
}
rc_api_update_rich_presence_response_t;

RC_EXPORT int RC_CCONV rc_api_init_update_rich_presence_request(rc_api_request_t* request, const rc_api_update_rich_presence_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_update_rich_presence_request_hosted(rc_api_request_t* request, const rc_api_update_rich_presence_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_update_rich_presence_server_response(rc_api_update_rich_presence_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_update_rich_presence_response(rc_api_update_rich_presence_response_t* response);


typedef struct rc_api_fetch_badge_range_request_t {
  uint32_t unused;
}
rc_api_fetch_badge_range_request_t;

typedef struct rc_api_fetch_badge_range_response_t {
  uint32_t first_badge_id;
  uint32_t next_badge_id;

  rc_api_response_t response;
}
rc_api_fetch_badge_range_response_t;

RC_EXPORT int RC_CCONV rc_api_init_fetch_badge_range_request(rc_api_request_t* request, const rc_api_fetch_badge_range_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_fetch_badge_range_request_hosted(rc_api_request_t* request, const rc_api_fetch_badge_range_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_fetch_badge_range_response(rc_api_fetch_badge_range_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_fetch_badge_range_server_response(rc_api_fetch_badge_range_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_fetch_badge_range_response(rc_api_fetch_badge_range_response_t* response);


typedef struct rc_api_add_game_hash_request_t {
  const char* username;
  const char* api_token;
  uint32_t game_id;
  uint32_t console_id;
  const char* title;
  const char* hash;
  const char* hash_description;
}
rc_api_add_game_hash_request_t;

typedef struct rc_api_add_game_hash_response_t {
  uint32_t game_id;

  rc_api_response_t response;
}
rc_api_add_game_hash_response_t;

RC_EXPORT int RC_CCONV rc_api_init_add_game_hash_request(rc_api_request_t* request, const rc_api_add_game_hash_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_add_game_hash_request_hosted(rc_api_request_t* request, const rc_api_add_game_hash_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_add_game_hash_response(rc_api_add_game_hash_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_add_game_hash_server_response(rc_api_add_game_hash_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_add_game_hash_response(rc_api_add_game_hash_response_t* response);

RC_END_C_DECLS

#endif
