import React from 'react';
import { View, Text, StyleSheet } from 'react-native';
import { colors, typography, spacing } from '../../theme';

interface StepIndicatorProps {
  currentStep: number; // 1-based
  totalSteps: number;
  labels?: string[];
}

export function StepIndicator({ currentStep, totalSteps, labels }: StepIndicatorProps) {
  return (
    <View style={styles.container} accessibilityRole="progressbar" accessibilityValue={{ min: 1, max: totalSteps, now: currentStep }}>
      <View style={styles.dotsRow}>
        {Array.from({ length: totalSteps }).map((_, idx) => {
          const step = idx + 1;
          const isCompleted = step < currentStep;
          const isCurrent = step === currentStep;
          return (
            <React.Fragment key={step}>
              {idx > 0 && (
                <View style={[styles.connector, isCompleted && styles.connectorCompleted]} />
              )}
              <View
                style={[
                  styles.dot,
                  isCurrent && styles.dotCurrent,
                  isCompleted && styles.dotCompleted,
                ]}
              >
                {isCompleted ? (
                  <Text style={styles.checkmark}></Text>
                ) : (
                  <Text style={[styles.dotNumber, (isCurrent || isCompleted) && styles.dotNumberActive]}>
                    {step}
                  </Text>
                )}
              </View>
            </React.Fragment>
          );
        })}
      </View>
      {labels && labels.length === totalSteps && (
        <View style={styles.labelsRow}>
          {labels.map((label, idx) => {
            const step = idx + 1;
            const isCurrent = step === currentStep;
            const isCompleted = step < currentStep;
            return (
              <Text
                key={step}
                style={[
                  styles.label,
                  isCurrent && styles.labelCurrent,
                  isCompleted && styles.labelCompleted,
                ]}
                numberOfLines={1}
              >
                {label}
              </Text>
            );
          })}
        </View>
      )}
    </View>
  );
}

const DOT_SIZE = 28;

const styles = StyleSheet.create({
  container: {
    paddingVertical: spacing.md,
    paddingHorizontal: spacing.xl,
  },
  dotsRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
  },
  dot: {
    width: DOT_SIZE,
    height: DOT_SIZE,
    borderRadius: DOT_SIZE / 2,
    borderWidth: 2,
    borderColor: colors.border,
    backgroundColor: colors.background,
    alignItems: 'center',
    justifyContent: 'center',
  },
  dotCurrent: {
    borderColor: colors.primary,
    backgroundColor: colors.primary,
  },
  dotCompleted: {
    borderColor: colors.primary,
    backgroundColor: colors.primary,
  },
  dotNumber: {
    ...typography.caption,
    fontWeight: '600',
    color: colors.textTertiary,
  },
  dotNumberActive: {
    color: colors.textInverse,
  },
  checkmark: {
    ...typography.caption,
    fontWeight: '700',
    color: colors.textInverse,
  },
  connector: {
    flex: 1,
    height: 2,
    backgroundColor: colors.border,
    marginHorizontal: spacing.xs,
  },
  connectorCompleted: {
    backgroundColor: colors.primary,
  },
  labelsRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    marginTop: spacing.sm,
  },
  label: {
    ...typography.caption,
    color: colors.textTertiary,
    flex: 1,
    textAlign: 'center',
  },
  labelCurrent: {
    color: colors.primary,
    fontWeight: '600',
  },
  labelCompleted: {
    color: colors.textSecondary,
  },
});
