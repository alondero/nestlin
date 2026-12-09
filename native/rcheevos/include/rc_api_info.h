#ifndef RC_API_INFO_H
#define RC_API_INFO_H

#include "rc_api_request.h"

#include <stdint.h>
#include <time.h>

RC_BEGIN_C_DECLS


typedef struct rc_api_fetch_achievement_info_request_t {
  const char* username;
  const char* api_token;
  uint32_t achievement_id;
  uint32_t first_entry;
  uint32_t count;
  uint32_t friends_only;
}
rc_api_fetch_achievement_info_request_t;

typedef struct rc_api_achievement_awarded_entry_t {
  const char* username;
  const char* avatar_url;
  time_t awarded;
}
rc_api_achievement_awarded_entry_t;

typedef struct rc_api_fetch_achievement_info_response_t {
  uint32_t id;
  uint32_t game_id;
  uint32_t num_awarded;
  uint32_t num_players;

  rc_api_achievement_awarded_entry_t* recently_awarded;
  uint32_t num_recently_awarded;

  rc_api_response_t response;
}
rc_api_fetch_achievement_info_response_t;

RC_EXPORT int RC_CCONV rc_api_init_fetch_achievement_info_request(rc_api_request_t* request, const rc_api_fetch_achievement_info_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_fetch_achievement_info_request_hosted(rc_api_request_t* request, const rc_api_fetch_achievement_info_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_fetch_achievement_info_response(rc_api_fetch_achievement_info_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_fetch_achievement_info_server_response(rc_api_fetch_achievement_info_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_fetch_achievement_info_response(rc_api_fetch_achievement_info_response_t* response);


typedef struct rc_api_fetch_leaderboard_info_request_t {
  uint32_t leaderboard_id;
  uint32_t count;
  uint32_t first_entry;
  const char* username;
}
rc_api_fetch_leaderboard_info_request_t;

typedef struct rc_api_lboard_info_entry_t {
  const char* username;
  const char* avatar_url;
  uint32_t rank;
  uint32_t index;
  int32_t score;
  time_t submitted;
}
rc_api_lboard_info_entry_t;

typedef struct rc_api_fetch_leaderboard_info_response_t {
  uint32_t id;
  int format;
  uint32_t lower_is_better;
  const char* title;
  const char* description;
  const char* definition;
  uint32_t game_id;
  const char* author;
  time_t created;
  time_t updated;

  rc_api_lboard_info_entry_t* entries;
  uint32_t num_entries;

  uint32_t total_entries;

  rc_api_response_t response;
}
rc_api_fetch_leaderboard_info_response_t;

RC_EXPORT int RC_CCONV rc_api_init_fetch_leaderboard_info_request(rc_api_request_t* request, const rc_api_fetch_leaderboard_info_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_fetch_leaderboard_info_request_hosted(rc_api_request_t* request, const rc_api_fetch_leaderboard_info_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_fetch_leaderboard_info_response(rc_api_fetch_leaderboard_info_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_fetch_leaderboard_info_server_response(rc_api_fetch_leaderboard_info_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_fetch_leaderboard_info_response(rc_api_fetch_leaderboard_info_response_t* response);


typedef struct rc_api_fetch_games_list_request_t {
  uint32_t console_id;
}
rc_api_fetch_games_list_request_t;

typedef struct rc_api_game_list_entry_t {
  uint32_t id;
  uint32_t num_achievements;
  uint32_t num_leaderboards;
  uint32_t points;
  const char* name;
  const char* image_name;
  const char* image_url;
  const char** supported_hashes;
  const char** unsupported_hashes;
  uint32_t num_supported_hashes;
  uint32_t num_unsupported_hashes;
}
rc_api_game_list_entry_t;

typedef struct rc_api_fetch_games_list_response_t {
  rc_api_game_list_entry_t* entries;
  uint32_t num_entries;

  rc_api_response_t response;
}
rc_api_fetch_games_list_response_t;

RC_EXPORT int RC_CCONV rc_api_init_fetch_games_list_request(rc_api_request_t* request, const rc_api_fetch_games_list_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_fetch_games_list_request_hosted(rc_api_request_t* request, const rc_api_fetch_games_list_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_fetch_games_list_response(rc_api_fetch_games_list_response_t* response, const char* server_response);
RC_EXPORT int RC_CCONV rc_api_process_fetch_games_list_server_response(rc_api_fetch_games_list_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_fetch_games_list_response(rc_api_fetch_games_list_response_t* response);


typedef struct rc_api_fetch_game_titles_request_t {
  const uint32_t* game_ids;
  uint32_t num_game_ids;
}
rc_api_fetch_game_titles_request_t;

typedef struct rc_api_game_title_entry_t {
  uint32_t id;
  const char* title;
  const char* image_name;
  const char* image_url;
}
rc_api_game_title_entry_t;

typedef struct rc_api_fetch_game_titles_response_t {
  rc_api_game_title_entry_t* entries;
  uint32_t num_entries;

  rc_api_response_t response;
}
rc_api_fetch_game_titles_response_t;

RC_EXPORT int RC_CCONV rc_api_init_fetch_game_titles_request(rc_api_request_t* request, const rc_api_fetch_game_titles_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_fetch_game_titles_request_hosted(rc_api_request_t* request, const rc_api_fetch_game_titles_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_fetch_game_titles_server_response(rc_api_fetch_game_titles_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_fetch_game_titles_response(rc_api_fetch_game_titles_response_t* response);


typedef struct rc_api_fetch_hash_library_request_t {
  uint32_t console_id;
} rc_api_fetch_hash_library_request_t;

typedef struct rc_api_hash_library_entry_t {
  const char* hash;
  uint32_t game_id;
} rc_api_hash_library_entry_t;

typedef struct rc_api_fetch_hash_library_response_t {
  rc_api_hash_library_entry_t* entries;
  uint32_t num_entries;

  rc_api_response_t response;
}
rc_api_fetch_hash_library_response_t;

RC_EXPORT int RC_CCONV rc_api_init_fetch_hash_library_request(rc_api_request_t* request, const rc_api_fetch_hash_library_request_t* api_params);
RC_EXPORT int RC_CCONV rc_api_init_fetch_hash_library_request_hosted(rc_api_request_t* request, const rc_api_fetch_hash_library_request_t* api_params, const rc_api_host_t* host);
RC_EXPORT int RC_CCONV rc_api_process_fetch_hash_library_server_response(rc_api_fetch_hash_library_response_t* response, const rc_api_server_response_t* server_response);
RC_EXPORT void RC_CCONV rc_api_destroy_fetch_hash_library_response(rc_api_fetch_hash_library_response_t* response);

RC_END_C_DECLS

#endif
