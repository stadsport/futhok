/*
 * FlowType's gesture (swipe) decoder; see gesture_policy.h.
 * Licensed under the Apache License, Version 2.0, like the rest of LatinIME.
 */

#include "suggest/policyimpl/gesture/gesture_policy.h"

#include <algorithm>
#include <cmath>
#ifdef HOST_TOOL
#include <cstdlib>
#endif

#include "suggest/core/dicnode/dic_node.h"
#include "suggest/core/layout/proximity_info.h"
#include "suggest/core/layout/proximity_info_state.h"
#include "suggest/core/session/dic_traverse_session.h"
#include "utils/char_utils.h"

namespace latinime {

#ifdef HOST_TOOL
// On the computer, typing-eval may override a value with FLOWTYPE_GESTURE_<NAME> for tuning.
static float tuned(const char *const name, const float value) {
    const char *const override = getenv(name);
    return override ? static_cast<float>(atof(override)) : value;
}
#else
static float tuned(const char *const name, const float value) {
    return value;
}
#endif

float GestureParams::LANGUAGE_WEIGHT = tuned("FLOWTYPE_GESTURE_LANGUAGE_WEIGHT", 12.0f);
float GestureParams::DOUBLE_LETTER_COST = tuned("FLOWTYPE_GESTURE_DOUBLE_LETTER_COST", 0.5f);
float GestureParams::END_SKIP_COST = tuned("FLOWTYPE_GESTURE_END_SKIP_COST", 4.0f);
float GestureParams::DEVIATION_FREE = tuned("FLOWTYPE_GESTURE_DEVIATION_FREE", 0.5f);
float GestureParams::DEVIATION_WEIGHT = tuned("FLOWTYPE_GESTURE_DEVIATION_WEIGHT", 4.0f);
float GestureParams::CAPITAL_COST = tuned("FLOWTYPE_GESTURE_CAPITAL_COST", 2.0f);
float GestureParams::END_SKIP_PER_KEY = tuned("FLOWTYPE_GESTURE_END_SKIP_PER_KEY", 2.0f);
int GestureParams::MAX_FIRST_LETTER_SKIPS =
        static_cast<int>(tuned("FLOWTYPE_GESTURE_MAX_FIRST_LETTER_SKIPS", 2.0f));
int GestureParams::MAX_CACHE_DIC_NODE_SIZE =
        static_cast<int>(tuned("FLOWTYPE_GESTURE_MAX_CACHE_DIC_NODE_SIZE", 300.0f));

const GestureTraversal GestureTraversal::sInstance;
const GestureWeighting GestureWeighting::sInstance;
const GestureScoring GestureScoring::sInstance;
const GestureSuggestPolicy GestureSuggestPolicy::sInstance;

static const float MAX_COST = static_cast<float>(MAX_VALUE_FOR_WEIGHTING);

/* static */ float GestureParams::getAlignCost(const ProximityInfo *const proximityInfo,
        const ProximityInfoState *const state, const int index, const int c) {
    const int keyIndex = proximityInfo->getKeyIndexOf(c);
    if (keyIndex == NOT_AN_INDEX) {
        return MAX_COST;
    }
    float cost = state->getProbability(index, keyIndex);
    // FlowType's split layout repeats some letters (g, v): the nearer copy counts.
    const std::vector<int> *const others = proximityInfo->getOtherKeyIndicesOf(c);
    if (others) {
        for (const int other : *others) {
            cost = std::min(cost, state->getProbability(index, other));
        }
    }
    return cost;
}

/* static */ float GestureParams::getDeviationCost(const ProximityInfo *const proximityInfo,
        const ProximityInfoState *const state, const int from, const int to) {
    if (to - from < 2) {
        return 0.0f;
    }
    const float x0 = state->getInputX(from), y0 = state->getInputY(from);
    const float dx = state->getInputX(to) - x0, dy = state->getInputY(to) - y0;
    const float length = hypotf(dx, dy);
    float worst = 0.0f;
    for (int i = from + 1; i < to; ++i) {
        const float px = state->getInputX(i) - x0, py = state->getInputY(i) - y0;
        float distance;
        if (length < 1.0f) {
            distance = hypotf(px, py);
        } else {
            const float t = std::max(0.0f, std::min(1.0f, (px * dx + py * dy) / (length * length)));
            distance = hypotf(px - t * dx, py - t * dy);
        }
        worst = std::max(worst, distance);
    }
    const float excess = std::max(0.0f,
            worst / static_cast<float>(proximityInfo->getMostCommonKeyWidth()) - DEVIATION_FREE);
    return DEVIATION_WEIGHT * excess * excess;
}

/* static */ bool GestureParams::isNearAfter(const ProximityInfo *const proximityInfo,
        const ProximityInfoState *const state, const int index, const int c) {
    const int keyIndex = proximityInfo->getKeyIndexOf(c);
    if (keyIndex == NOT_AN_INDEX) {
        return false;
    }
    if (state->isKeyInSerchKeysAfterIndex(index, keyIndex)) {
        return true;
    }
    const std::vector<int> *const others = proximityInfo->getOtherKeyIndicesOf(c);
    if (others) {
        for (const int other : *others) {
            if (state->isKeyInSerchKeysAfterIndex(index, other)) {
                return true;
            }
        }
    }
    return false;
}

static int baseLower(const int codePoint) {
    return CharUtils::toBaseLowerCase(codePoint);
}

// The letter before this node's letter in the current word, or NOT_A_CODE_POINT.
static int previousLetter(const DicNode *const dicNode) {
    const int count = dicNode->getNodeCodePointCount();
    if (count < 2) {
        return NOT_A_CODE_POINT;
    }
    return baseLower(dicNode->getOutputWordBuf()[count - 2]);
}

// The letter is the same as the one before it ("ll"), so it may share that letter's point.
static bool isRepeatedLetter(const DicNode *const dicNode) {
    return previousLetter(dicNode) == baseLower(dicNode->getNodeCodePoint())
            && dicNode->getNodeCodePointCount() >= 2;
}

// ---- Traversal ----

bool GestureTraversal::isOmission(const DicTraverseSession *const traverseSession,
        const DicNode *const dicNode, const DicNode *const childDicNode,
        const bool allowsErrorCorrections) const {
    // Letters without a key (apostrophes, hyphens) are skipped for free: "dont" gives "don't".
    return childDicNode->canBeIntentionalOmission()
            && traverseSession->getProximityInfo()->getKeyIndexOf(
                    baseLower(childDicNode->getNodeCodePoint())) == NOT_AN_INDEX;
}

ProximityType GestureTraversal::getProximityType(const DicTraverseSession *const traverseSession,
        const DicNode *const dicNode, const DicNode *const childDicNode) const {
    const int c = baseLower(childDicNode->getNodeCodePoint());
    if (isRepeatedLetter(childDicNode)) {
        return MATCH_CHAR;
    }
    const ProximityInfoState *const state = traverseSession->getProximityInfoState(0);
    const int index = dicNode->getInputIndex(0);
    if (index >= state->size()) {
        return UNRELATED_CHAR;
    }
    return GestureParams::isNearAfter(traverseSession->getProximityInfo(), state, index, c)
            ? MATCH_CHAR : UNRELATED_CHAR;
}

bool GestureTraversal::isPossibleOmissionChildNode(const DicTraverseSession *const traverseSession,
        const DicNode *const parentDicNode, const DicNode *const dicNode) const {
    return getProximityType(traverseSession, parentDicNode, dicNode) == MATCH_CHAR;
}

// ---- Weighting ----

float GestureWeighting::getOmissionCost(const DicNode *const parentDicNode,
        const DicNode *const dicNode) const {
    return 0.0f;
}

float GestureWeighting::getMatchedCost(const DicTraverseSession *const traverseSession,
        const DicNode *const dicNode, DicNode_InputStateG *inputStateG) const {
    const ProximityInfoState *const state = traverseSession->getProximityInfoState(0);
    const ProximityInfo *const proximityInfo = traverseSession->getProximityInfo();
    const int size = state->size();
    const int start = dicNode->getInputIndex(0);
    const int c = baseLower(dicNode->getNodeCodePoint());
    // A capital after a capital ("NASA", not "Tom" or "I") costs CAPITAL_COST.
    const int codePoint = dicNode->getNodeCodePoint();
    const int count = dicNode->getNodeCodePointCount();
    const int previous = count >= 2 ? dicNode->getOutputWordBuf()[count - 2] : NOT_A_CODE_POINT;
    const float capitalCost = CharUtils::toLowerCase(codePoint) != codePoint
            && previous != NOT_A_CODE_POINT && CharUtils::toLowerCase(previous) != previous
            ? GestureParams::CAPITAL_COST : 0.0f;

    inputStateG->mNeedsToUpdateInputStateG = true;
    inputStateG->mPointerId = 0;
    inputStateG->mPrevCodePoint = c;
    inputStateG->mTerminalDiffCost = 0.0f;
    inputStateG->mRawLength = 0.0f;
    inputStateG->mDoubleLetterLevel = NOT_A_DOUBLE_LETTER;

    if (isRepeatedLetter(dicNode) && start > 0) {
        // Shares the previous letter's point.
        inputStateG->mInputIndex = static_cast<int16_t>(start);
        return GestureParams::DOUBLE_LETTER_COST + capitalCost;
    }
    inputStateG->mInputIndex = static_cast<int16_t>(start);
    if (start >= size) {
        return MAX_COST;
    }
    // The first letter of a word starts the stroke.
    const int last = dicNode->getNodeCodePointCount() <= 1
            ? std::min(size - 1, start + GestureParams::MAX_FIRST_LETTER_SKIPS) : size - 1;
    float skipped = 0.0f; // skip costs of the points passed, less their cheapest costs
    float best = MAX_COST;
    int bestIndex = NOT_AN_INDEX;
    for (int i = start; i <= last; ++i) {
        const float align = GestureParams::getAlignCost(proximityInfo, state, i, c);
        float cost = skipped + align - state->getMinPointCost(i);
        // The straight-line check only matters for a point that could still be the best.
        if (cost < best && start > 0) {
            cost += GestureParams::getDeviationCost(proximityInfo, state, start - 1, i);
        }
        if (cost < best) {
            best = cost;
            bestIndex = i;
        }
        skipped += state->getProbability(i, NOT_AN_INDEX) - state->getMinPointCost(i);
        if (skipped >= best) {
            break; // every later point costs at least this much
        }
    }
    if (bestIndex == NOT_AN_INDEX || best >= MAX_COST) {
        return MAX_COST;
    }
    inputStateG->mInputIndex = static_cast<int16_t>(bestIndex + 1);
    return best + capitalCost;
}

float GestureWeighting::getCompletionCost(const DicTraverseSession *const traverseSession,
        const DicNode *const dicNode) const {
    // The stroke is used up: only a repeated last letter ("all") may follow.
    return isRepeatedLetter(dicNode) ? GestureParams::DOUBLE_LETTER_COST : MAX_COST;
}

float GestureWeighting::getTerminalInsertionCost(const DicTraverseSession *const traverseSession,
        const DicNode *const dicNode) const {
    // The word ends before the stroke does: the points left over are skipped.
    const ProximityInfoState *const state = traverseSession->getProximityInfoState(0);
    // Scaled by how much stroke is left: up to a key width costs in proportion, and each key
    // width beyond that END_SKIP_PER_KEY more.
    const int lastAligned = std::max(0, dicNode->getInputIndex(0) - 1);
    const float left = static_cast<float>(state->getLengthCache(state->size() - 1)
            - state->getLengthCache(lastAligned))
            / static_cast<float>(traverseSession->getProximityInfo()->getMostCommonKeyWidth());
    float cost = GestureParams::END_SKIP_COST * std::min(1.0f, left)
            + GestureParams::END_SKIP_PER_KEY * std::max(0.0f, left - 1.0f);
    for (int i = dicNode->getInputIndex(0); i < state->size(); ++i) {
        cost += state->getProbability(i, NOT_AN_INDEX) - state->getMinPointCost(i);
    }
    return cost;
}

ErrorTypeUtils::ErrorType GestureWeighting::getErrorType(const CorrectionType correctionType,
        const DicTraverseSession *const traverseSession, const DicNode *const parentDicNode,
        const DicNode *const dicNode) const {
    switch (correctionType) {
        case CT_MATCH:
            return ErrorTypeUtils::PROXIMITY_CORRECTION;
        case CT_OMISSION:
            return ErrorTypeUtils::INTENTIONAL_OMISSION;
        case CT_COMPLETION:
            return ErrorTypeUtils::COMPLETION;
        default:
            return ErrorTypeUtils::NOT_AN_ERROR;
    }
}

// ---- Scoring ----

int GestureScoring::calculateFinalScore(const float compoundDistance, const int inputSize,
        const ErrorTypeUtils::ErrorType containedErrorTypes, const bool forceCommit,
        const bool boostExactMatches, const bool hasProbabilityZero) const {
    // Lower distance, higher score; the Java side only ranks gesture results.
    const float score = 1000000.0f - compoundDistance * 10000.0f;
    return static_cast<int>(std::max(score, -1000000000.0f));
}
} // namespace latinime
