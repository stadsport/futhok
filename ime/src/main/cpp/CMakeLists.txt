cmake_minimum_required(VERSION 3.22.1)
project(jni_latinime CXX)

# Source list copied from third_party/latinime/native/jni/Android.bp (libjni_latinime).
set(LATINIME ${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/latinime/native/jni)

add_library(jni_latinime SHARED
    ${LATINIME}/com_android_inputmethod_keyboard_ProximityInfo.cpp
    ${LATINIME}/com_android_inputmethod_latin_BinaryDictionary.cpp
    ${LATINIME}/com_android_inputmethod_latin_BinaryDictionaryUtils.cpp
    ${LATINIME}/com_android_inputmethod_latin_DicTraverseSession.cpp
    ${LATINIME}/jni_common.cpp
    ${LATINIME}/src/dictionary/header/header_policy.cpp
    ${LATINIME}/src/dictionary/header/header_read_write_utils.cpp
    ${LATINIME}/src/dictionary/property/ngram_context.cpp
    ${LATINIME}/src/dictionary/structure/dictionary_structure_with_buffer_policy_factory.cpp
    ${LATINIME}/src/dictionary/structure/pt_common/bigram/bigram_list_read_write_utils.cpp
    ${LATINIME}/src/dictionary/structure/pt_common/dynamic_pt_gc_event_listeners.cpp
    ${LATINIME}/src/dictionary/structure/pt_common/dynamic_pt_reading_helper.cpp
    ${LATINIME}/src/dictionary/structure/pt_common/dynamic_pt_reading_utils.cpp
    ${LATINIME}/src/dictionary/structure/pt_common/dynamic_pt_updating_helper.cpp
    ${LATINIME}/src/dictionary/structure/pt_common/dynamic_pt_writing_utils.cpp
    ${LATINIME}/src/dictionary/structure/pt_common/patricia_trie_reading_utils.cpp
    ${LATINIME}/src/dictionary/structure/pt_common/shortcut/shortcut_list_reading_utils.cpp
    ${LATINIME}/src/dictionary/structure/v2/patricia_trie_policy.cpp
    ${LATINIME}/src/dictionary/structure/v2/ver2_patricia_trie_node_reader.cpp
    ${LATINIME}/src/dictionary/structure/v2/ver2_pt_node_array_reader.cpp
    ${LATINIME}/src/dictionary/structure/v4/ver4_dict_buffers.cpp
    ${LATINIME}/src/dictionary/structure/v4/ver4_dict_constants.cpp
    ${LATINIME}/src/dictionary/structure/v4/ver4_patricia_trie_node_reader.cpp
    ${LATINIME}/src/dictionary/structure/v4/ver4_patricia_trie_node_writer.cpp
    ${LATINIME}/src/dictionary/structure/v4/ver4_patricia_trie_policy.cpp
    ${LATINIME}/src/dictionary/structure/v4/ver4_patricia_trie_reading_utils.cpp
    ${LATINIME}/src/dictionary/structure/v4/ver4_patricia_trie_writing_helper.cpp
    ${LATINIME}/src/dictionary/structure/v4/ver4_pt_node_array_reader.cpp
    ${LATINIME}/src/dictionary/structure/v4/content/dynamic_language_model_probability_utils.cpp
    ${LATINIME}/src/dictionary/structure/v4/content/language_model_dict_content.cpp
    ${LATINIME}/src/dictionary/structure/v4/content/language_model_dict_content_global_counters.cpp
    ${LATINIME}/src/dictionary/structure/v4/content/shortcut_dict_content.cpp
    ${LATINIME}/src/dictionary/structure/v4/content/sparse_table_dict_content.cpp
    ${LATINIME}/src/dictionary/structure/v4/content/terminal_position_lookup_table.cpp
    ${LATINIME}/src/dictionary/utils/buffer_with_extendable_buffer.cpp
    ${LATINIME}/src/dictionary/utils/byte_array_utils.cpp
    ${LATINIME}/src/dictionary/utils/dict_file_writing_utils.cpp
    ${LATINIME}/src/dictionary/utils/file_utils.cpp
    ${LATINIME}/src/dictionary/utils/forgetting_curve_utils.cpp
    ${LATINIME}/src/dictionary/utils/format_utils.cpp
    ${LATINIME}/src/dictionary/utils/mmapped_buffer.cpp
    ${LATINIME}/src/dictionary/utils/multi_bigram_map.cpp
    ${LATINIME}/src/dictionary/utils/probability_utils.cpp
    ${LATINIME}/src/dictionary/utils/sparse_table.cpp
    ${LATINIME}/src/dictionary/utils/trie_map.cpp
    ${LATINIME}/src/suggest/core/suggest.cpp
    ${LATINIME}/src/suggest/core/dicnode/dic_node.cpp
    ${LATINIME}/src/suggest/core/dicnode/dic_node_utils.cpp
    ${LATINIME}/src/suggest/core/dicnode/dic_nodes_cache.cpp
    ${LATINIME}/src/suggest/core/dictionary/dictionary.cpp
    ${LATINIME}/src/suggest/core/dictionary/dictionary_utils.cpp
    ${LATINIME}/src/suggest/core/dictionary/digraph_utils.cpp
    ${LATINIME}/src/suggest/core/dictionary/error_type_utils.cpp
    ${LATINIME}/src/suggest/core/layout/additional_proximity_chars.cpp
    ${LATINIME}/src/suggest/core/layout/proximity_info.cpp
    ${LATINIME}/src/suggest/core/layout/proximity_info_params.cpp
    ${LATINIME}/src/suggest/core/layout/proximity_info_state.cpp
    ${LATINIME}/src/suggest/core/layout/proximity_info_state_utils.cpp
    ${LATINIME}/src/suggest/core/policy/weighting.cpp
    ${LATINIME}/src/suggest/core/session/dic_traverse_session.cpp
    ${LATINIME}/src/suggest/core/result/suggestion_results.cpp
    ${LATINIME}/src/suggest/core/result/suggestions_output_utils.cpp
    ${LATINIME}/src/suggest/policyimpl/gesture/gesture_suggest_policy_factory.cpp
    ${LATINIME}/src/suggest/policyimpl/gesture/gesture_policy.cpp
    ${LATINIME}/src/suggest/policyimpl/typing/scoring_params.cpp
    ${LATINIME}/src/suggest/policyimpl/typing/typing_scoring.cpp
    ${LATINIME}/src/suggest/policyimpl/typing/typing_suggest_policy.cpp
    ${LATINIME}/src/suggest/policyimpl/typing/typing_traversal.cpp
    ${LATINIME}/src/suggest/policyimpl/typing/typing_weighting.cpp
    ${LATINIME}/src/utils/autocorrection_threshold_utils.cpp
    ${LATINIME}/src/utils/char_utils.cpp
    ${LATINIME}/src/utils/jni_data_utils.cpp
    ${LATINIME}/src/utils/log_utils.cpp
    ${LATINIME}/src/utils/time_keeper.cpp
    ${LATINIME}/src/dictionary/structure/backward/v402/ver4_dict_buffers.cpp
    ${LATINIME}/src/dictionary/structure/backward/v402/ver4_dict_constants.cpp
    ${LATINIME}/src/dictionary/structure/backward/v402/ver4_patricia_trie_node_reader.cpp
    ${LATINIME}/src/dictionary/structure/backward/v402/ver4_patricia_trie_node_writer.cpp
    ${LATINIME}/src/dictionary/structure/backward/v402/ver4_patricia_trie_policy.cpp
    ${LATINIME}/src/dictionary/structure/backward/v402/ver4_patricia_trie_reading_utils.cpp
    ${LATINIME}/src/dictionary/structure/backward/v402/ver4_patricia_trie_writing_helper.cpp
    ${LATINIME}/src/dictionary/structure/backward/v402/ver4_pt_node_array_reader.cpp
    ${LATINIME}/src/dictionary/structure/backward/v402/content/bigram_dict_content.cpp
    ${LATINIME}/src/dictionary/structure/backward/v402/content/probability_dict_content.cpp
    ${LATINIME}/src/dictionary/structure/backward/v402/content/shortcut_dict_content.cpp
    ${LATINIME}/src/dictionary/structure/backward/v402/content/sparse_table_dict_content.cpp
    ${LATINIME}/src/dictionary/structure/backward/v402/content/terminal_position_lookup_table.cpp
    ${LATINIME}/src/dictionary/structure/backward/v402/bigram/ver4_bigram_list_policy.cpp
)

target_include_directories(jni_latinime PRIVATE ${LATINIME}/src)
# Upstream flags, without -Werror so a newer compiler's warnings are reported, not fatal.
target_compile_options(jni_latinime PRIVATE
    -Wall -Wextra -Wformat=2 -Wcast-qual -Wcast-align -Wwrite-strings -Wfloat-equal
    -Wpointer-arith -Winit-self -Wredundant-decls -Woverloaded-virtual -Wsign-promo
    -Wno-system-headers -Wno-format-nonliteral -Wno-unused-parameter -Wno-unused-function)
# FlowType: optimized in debug builds too. Unoptimized, swipe decoding took 100-200 ms a word
# (task 10c), and the debug build is the one used on the phone during development.
target_compile_options(jni_latinime PRIVATE -O2)
target_link_libraries(jni_latinime PRIVATE log)
