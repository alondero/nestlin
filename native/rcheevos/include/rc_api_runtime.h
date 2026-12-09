#ifndef RC_API_RUNTIME_H
#define RC_API_RUNTIME_H

#include "rc_api_request.h"

#include <stdint.h>
#include <time.h>

RC_BEGIN_C_DECLS


typedef struct rc_api_fetch_image_request_t {
  const char* image_name;
  uint32_t image_type;
}
rc_api_fetch_image_request_t;

#define RC_IMAGE_TYPE_GAME 1
#define RC_IMAGE_TYPE_ACHIEVEMENT 2
#define RC_IMAGE_TYPE_ACHIEVEMENT_LOCKED 3
#define RC_IMAGE_TYPE_USER 4

RC_EXPORT int RC_CCONV rc_api_init_fetch_image_request(rc_api_request_t* request, const rc_api_fetch_image_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_fetch_image_request_hosted(rc_api_request_t* request, const rc_api_fetch_image_request_t* api_params, const rc_api_host_t* host);


typedef struct rc_api_resolve_hash_request_t {
  const char* username;
  const char* api_token;
  const char* game_hash;
}
rc_api_resolve_hash_request_t;

typedef struct rc_api_resolve_hash_response_t {
  uint32_t game_id;

  rc_api_response_t response;
}
rc_api_resolve_hash_response_t;

RC_EXPORT int RC_CCONV rc_api_init_resolve_hash_request(rc_api_request_t* request, const rc_api_resolve_hash_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_resolve_hash_request_hosted(rc_api_request_t* request, const rc_api_resolve_hash_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_resolve_hash_response(rc_api_resolve_hash_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_resolve_hash_server_response(rc_api_resolve_hash_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_resolve_hash_response(rc_api_resolve_hash_response_t* response);


typedef struct rc_api_fetch_game_data_request_t {
  const char* username;
  const char* api_token;
  uint32_t game_id;
  const char* game_hash;
}
rc_api_fetch_game_data_request_t;

typedef struct rc_api_leaderboard_definition_t {
  uint32_t id;
  int format;
  const char* title;
  const char* description;
  const char* definition;
  uint8_t lower_is_better;
  uint8_t hidden;
}
rc_api_leaderboard_definition_t;

typedef struct rc_api_achievement_definition_t {
  uint32_t id;
  uint32_t points;
  uint32_t category;
  const char* title;
  const char* description;
  const char* definition;
  const char* author;
  const char* badge_name;
  time_t created;
  time_t updated;
  uint32_t type;
  float rarity;
  float rarity_hardcore;
  const char* badge_url;
  const char* badge_locked_url;
}
rc_api_achievement_definition_t;

#define RC_ACHIEVEMENT_CATEGORY_CORE 3
#define RC_ACHIEVEMENT_CATEGORY_UNOFFICIAL 5

#define RC_ACHIEVEMENT_TYPE_STANDARD 0
#define RC_ACHIEVEMENT_TYPE_MISSABLE 1
#define RC_ACHIEVEMENT_TYPE_PROGRESSION 2
#define RC_ACHIEVEMENT_TYPE_WIN 3

typedef struct rc_api_fetch_game_data_response_t {
  uint32_t id;
  uint32_t console_id;
  const char* title;
  const char* image_name;
  const char* image_url;
  const char* rich_presence_script;

  rc_api_achievement_definition_t* achievements;
  uint32_t num_achievements;

  rc_api_leaderboard_definition_t* leaderboards;
  uint32_t num_leaderboards;

  rc_api_response_t response;
}
rc_api_fetch_game_data_response_t;

RC_EXPORT int RC_CCONV rc_api_init_fetch_game_data_request(rc_api_request_t* request, const rc_api_fetch_game_data_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_fetch_game_data_request_hosted(rc_api_request_t* request, const rc_api_fetch_game_data_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_fetch_game_data_response(rc_api_fetch_game_data_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_fetch_game_data_server_response(rc_api_fetch_game_data_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_fetch_game_data_response(rc_api_fetch_game_data_response_t* response);


typedef struct rc_api_fetch_game_sets_request_t {
  const char* username;
  const char* api_token;
  uint32_t game_id;
  const char* game_hash;
}
rc_api_fetch_game_sets_request_t;

#define RC_ACHIEVEMENT_SET_TYPE_CORE 0
#define RC_ACHIEVEMENT_SET_TYPE_BONUS 1
#define RC_ACHIEVEMENT_SET_TYPE_SPECIALTY 2
#define RC_ACHIEVEMENT_SET_TYPE_EXCLUSIVE 3

typedef struct rc_api_achievement_set_definition_t {
  uint32_t id;
  uint32_t game_id;
  const char* title;
  const char* image_name;
  const char* image_url;

  rc_api_achievement_definition_t* achievements;
  uint32_t num_achievements;

  rc_api_leaderboard_definition_t* leaderboards;
  uint32_t num_leaderboards;

  uint8_t type;
}
rc_api_achievement_set_definition_t;

typedef struct rc_api_fetch_game_sets_response_t {
  uint32_t id;
  uint32_t console_id;
  const char* title;
  const char* image_name;
  const char* image_url;
  const char* rich_presence_script;
  uint32_t session_game_id;

  rc_api_achievement_set_definition_t* sets;
  uint32_t num_sets;

  rc_api_response_t response;
}
rc_api_fetch_game_sets_response_t;

RC_EXPORT int RC_CCONV rc_api_init_fetch_game_sets_request(rc_api_request_t* request, const rc_api_fetch_game_sets_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_fetch_game_sets_request_hosted(rc_api_request_t* request, const rc_api_fetch_game_sets_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_fetch_game_sets_server_response(rc_api_fetch_game_sets_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_fetch_game_sets_response(rc_api_fetch_game_sets_response_t* response);


typedef struct rc_api_ping_request_t {
  const char* username;
  const char* api_token;
  uint32_t game_id;
  const char* rich_presence;
  const char* game_hash;
  uint32_t hardcore;
}
rc_api_ping_request_t;

typedef struct rc_api_ping_response_t {
  rc_api_response_t response;
}
rc_api_ping_response_t;

RC_EXPORT int RC_CCONV rc_api_init_ping_request(rc_api_request_t* request, const rc_api_ping_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_ping_request_hosted(rc_api_request_t* request, const rc_api_ping_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_ping_response(rc_api_ping_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_ping_server_response(rc_api_ping_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_ping_response(rc_api_ping_response_t* response);


typedef struct rc_api_award_achievement_request_t {
  const char* username;
  const char* api_token;
  uint32_t achievement_id;
  uint32_t hardcore;
  const char* game_hash;
  uint32_t seconds_since_unlock;
}
rc_api_award_achievement_request_t;

typedef struct rc_api_award_achievement_response_t {
  uint32_t awarded_achievement_id;
  uint32_t new_player_score;
  uint32_t new_player_score_softcore;
  uint32_t achievements_remaining;

  rc_api_response_t response;
}
rc_api_award_achievement_response_t;

RC_EXPORT int RC_CCONV rc_api_init_award_achievement_request(rc_api_request_t* request, const rc_api_award_achievement_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_award_achievement_request_hosted(rc_api_request_t* request, const rc_api_award_achievement_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_award_achievement_response(rc_api_award_achievement_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_award_achievement_server_response(rc_api_award_achievement_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_award_achievement_response(rc_api_award_achievement_response_t* response);


typedef struct rc_api_submit_lboard_entry_request_t {
  const char* username;
  const char* api_token;
  uint32_t leaderboard_id;
  int32_t score;
  const char* game_hash;
  uint32_t seconds_since_completion;
}
rc_api_submit_lboard_entry_request_t;

typedef struct rc_api_lboard_entry_t {
  const char* username;
  uint32_t rank;
  int32_t score;
}
rc_api_lboard_entry_t;

typedef struct rc_api_submit_lboard_entry_response_t {
  int32_t submitted_score;
  int32_t best_score;
  uint32_t new_rank;
  uint32_t num_entries;

  rc_api_lboard_entry_t* top_entries;
  uint32_t num_top_entries;

  rc_api_response_t response;
}
rc_api_submit_lboard_entry_response_t;

RC_EXPORT int RC_CCONV rc_api_init_submit_lboard_entry_request(rc_api_request_t* request, const rc_api_submit_lboard_entry_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_submit_lboard_entry_request_hosted(rc_api_request_t* request, const rc_api_submit_lboard_entry_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_submit_lboard_entry_response(rc_api_submit_lboard_entry_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_submit_lboard_entry_server_response(rc_api_submit_lboard_entry_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_submit_lboard_entry_response(rc_api_submit_lboard_entry_response_t* response);

RC_END_C_DECLS

#endif
