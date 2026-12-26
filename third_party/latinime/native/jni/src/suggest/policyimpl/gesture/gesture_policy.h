/*
 * FlowType's gesture (swipe) decoder: the gesture SuggestPolicy that open-source LatinIME lacks.
 * Licensed under the Apache License, Version 2.0, like the rest of LatinIME.
 *
 * How it works (docs/DECISIONS.md, "Swipe typing"):
 * - ProximityInfoState prepares the stroke for geometric input: it resamples the points and gives
 *   each sampled point a cost (-log probability) of being skipped, and of standing for each key.
 * - The dictionary search walks the trie one letter per round, as for typing. Each letter is
 *   aligned to the cheapest point at or after the previous letter's point, paying the skip cost
 *   of every point passed on the way. A repeated letter ("ll") may share its point.
 * - A word must use up the stroke: at its end, the points left over are paid as skips.
 * - Nodes that have used up different amounts of the stroke are compared fairly by subtracting,
 *   for every point used, the cheapest cost that point could have had (an A*-style offset).
 * - The word's language model cost (with the previous word) is added at the end.
 */

#ifndef LATINIME_FLOWTYPE_GESTURE_POLICY_H
#define LATINIME_FLOWTYPE_GESTURE_POLICY_H

#include "defines.h"
#include "suggest/core/dicnode/dic_node.h"
#include "suggest/core/dicnode/dic_node_vector.h"
#include "suggest/core/policy/scoring.h"
#include "suggest/core/policy/suggest_policy.h"
#include "suggest/core/policy/traversal.h"
#include "suggest/core/policy/weighting.h"

namespace latinime {

class ProximityInfo;
class ProximityInfoState;

// Tuning values, in the units of ProximityInfoState's costs (natural log).
class GestureParams {
 public:
    // How much the word's language cost (0 for the likeliest words, 1 for the rarest) counts.
    static float LANGUAGE_WEIGHT;
    // The cost of aligning a repeated letter ("ll") to the same point as the first one.
    static float DOUBLE_LETTER_COST;
    // Extra cost when a word ends before the stroke does, for a key width or more left over.
    static float END_SKIP_COST;
    // FlowType: and END_SKIP_PER_KEY for each key width left over beyond the first, so a long
    // stroke can't be explained by a short word that stops early ("archbishop" as "a").
    // Between two letters the stroke should run straight: points skipped farther than
    // DEVIATION_FREE key widths from the line between the letters' points cost
    // DEVIATION_WEIGHT per key width squared beyond that.
    static float DEVIATION_FREE;
    static float DEVIATION_WEIGHT;
    // Swipes carry no case: each capital right after another (acronyms, not names) costs this.
    static float CAPITAL_COST;
    static float END_SKIP_PER_KEY;
    // The first letter may skip at most this many sampled points.
    static int MAX_FIRST_LETTER_SKIPS;
    // Search width: how many partial words are kept each round.
    static int MAX_CACHE_DIC_NODE_SIZE;

    // The cost of aligning the letter c to sampled point index: the cheaper of its keys.
    static float getAlignCost(const ProximityInfo *const proximityInfo,
            const ProximityInfoState *const state, const int index, const int c);
    // The cost of the stroke bending away from the straight line from sampled point from to
    // sampled point to, at the points between them.
    static float getDeviationCost(const ProximityInfo *const proximityInfo,
            const ProximityInfoState *const state, const int from, const int to);
    // Whether a key for c is near the stroke from sampled point index on.
    static bool isNearAfter(const ProximityInfo *const proximityInfo,
            const ProximityInfoState *const state, const int index, const int c);

 private:
    DISALLOW_IMPLICIT_CONSTRUCTORS(GestureParams);
};

class GestureTraversal : public Traversal {
 public:
    static const GestureTraversal *getInstance() { return &sInstance; }

    int getMaxPointerCount() const { return MAX_POINTER_COUNT_G; }
    bool allowsErrorCorrections(const DicNode *const dicNode) const { return false; }
    bool isOmission(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode, const DicNode *const childDicNode,
            const bool allowsErrorCorrections) const;
    bool isSpaceSubstitutionTerminal(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode) const { return false; }
    bool isSpaceOmissionTerminal(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode) const { return false; }
    bool shouldDepthLevelCache(const DicTraverseSession *const traverseSession) const {
        return false;
    }
    bool shouldNodeLevelCache(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode) const { return false; }
    bool canDoLookAheadCorrection(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode) const { return false; }
    ProximityType getProximityType(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode, const DicNode *const childDicNode) const;
    bool needsToTraverseAllUserInput() const { return true; }
    float getMaxSpatialDistance() const { return 1.0f; }
    int getDefaultExpandDicNodeSize() const {
        return DicNodeVector::DEFAULT_NODES_SIZE_FOR_OPTIMIZATION;
    }
    int getMaxCacheSize(const int inputSize, const float weightForLocale) const {
        return GestureParams::MAX_CACHE_DIC_NODE_SIZE;
    }
    int getTerminalCacheSize() const { return MAX_RESULTS; }
    bool isPossibleOmissionChildNode(const DicTraverseSession *const traverseSession,
            const DicNode *const parentDicNode, const DicNode *const dicNode) const;
    bool isGoodToTraverseNextWord(const DicNode *const dicNode, const int probability) const {
        return false;
    }

 private:
    DISALLOW_COPY_AND_ASSIGN(GestureTraversal);
    static const GestureTraversal sInstance;
    GestureTraversal() {}
    ~GestureTraversal() {}
};

class GestureWeighting : public Weighting {
 public:
    static const GestureWeighting *getInstance() { return &sInstance; }

 protected:
    float getTerminalSpatialCost(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode) const { return 0.0f; }
    float getOmissionCost(const DicNode *const parentDicNode, const DicNode *const dicNode) const;
    float getMatchedCost(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode, DicNode_InputStateG *inputStateG) const;
    bool isProximityDicNode(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode) const { return false; }
    float getTranspositionCost(const DicTraverseSession *const traverseSession,
            const DicNode *const parentDicNode, const DicNode *const dicNode) const {
        return static_cast<float>(MAX_VALUE_FOR_WEIGHTING);
    }
    float getInsertionCost(const DicTraverseSession *const traverseSession,
            const DicNode *const parentDicNode, const DicNode *const dicNode) const {
        return static_cast<float>(MAX_VALUE_FOR_WEIGHTING);
    }
    float getSpaceOmissionCost(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode, DicNode_InputStateG *const inputStateG) const {
        return static_cast<float>(MAX_VALUE_FOR_WEIGHTING);
    }
    float getNewWordBigramLanguageCost(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode, MultiBigramMap *const multiBigramMap) const {
        return static_cast<float>(MAX_VALUE_FOR_WEIGHTING);
    }
    float getCompletionCost(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode) const;
    float getTerminalInsertionCost(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode) const;
    float getTerminalLanguageCost(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode, float dicNodeLanguageImprobability) const {
        return dicNodeLanguageImprobability * GestureParams::LANGUAGE_WEIGHT;
    }
    bool needsToNormalizeCompoundDistance() const { return false; }
    float getAdditionalProximityCost() const { return static_cast<float>(MAX_VALUE_FOR_WEIGHTING); }
    float getSubstitutionCost() const { return static_cast<float>(MAX_VALUE_FOR_WEIGHTING); }
    float getSpaceSubstitutionCost(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode) const {
        return static_cast<float>(MAX_VALUE_FOR_WEIGHTING);
    }
    ErrorTypeUtils::ErrorType getErrorType(const CorrectionType correctionType,
            const DicTraverseSession *const traverseSession,
            const DicNode *const parentDicNode, const DicNode *const dicNode) const;

 private:
    DISALLOW_COPY_AND_ASSIGN(GestureWeighting);
    static const GestureWeighting sInstance;
    GestureWeighting() {}
    ~GestureWeighting() {}
};

class GestureScoring : public Scoring {
 public:
    static const GestureScoring *getInstance() { return &sInstance; }

    int calculateFinalScore(const float compoundDistance, const int inputSize,
            const ErrorTypeUtils::ErrorType containedErrorTypes, const bool forceCommit,
            const bool boostExactMatches, const bool hasProbabilityZero) const;
    void getMostProbableString(const DicTraverseSession *const traverseSession,
            const float weightOfLangModelVsSpatialModel,
            SuggestionResults *const outSuggestionResults) const {}
    float getAdjustedWeightOfLangModelVsSpatialModel(DicTraverseSession *const traverseSession,
            DicNode *const terminals, const int size) const { return 1.0f; }
    float getDoubleLetterDemotionDistanceCost(const DicNode *const terminalDicNode) const {
        return 0.0f;
    }
    bool autoCorrectsToMultiWordSuggestionIfTop() const { return false; }
    bool sameAsTyped(const DicTraverseSession *const traverseSession,
            const DicNode *const dicNode) const { return false; }

 private:
    DISALLOW_COPY_AND_ASSIGN(GestureScoring);
    static const GestureScoring sInstance;
    GestureScoring() {}
    ~GestureScoring() {}
};

class GestureSuggestPolicy : public SuggestPolicy {
 public:
    static const SuggestPolicy *getPolicy() { return &sInstance; }

    GestureSuggestPolicy() {}
    virtual ~GestureSuggestPolicy() {}
    const Traversal *getTraversal() const { return GestureTraversal::getInstance(); }
    const Scoring *getScoring() const { return GestureScoring::getInstance(); }
    const Weighting *getWeighting() const { return GestureWeighting::getInstance(); }

 private:
    DISALLOW_COPY_AND_ASSIGN(GestureSuggestPolicy);
    static const GestureSuggestPolicy sInstance;
};
} // namespace latinime
#endif // LATINIME_FLOWTYPE_GESTURE_POLICY_H
