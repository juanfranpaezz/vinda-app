import React, { useRef, useState } from 'react';
import {
  Modal,
  View,
  Text,
  StyleSheet,
  Pressable,
  FlatList,
  useWindowDimensions,
  Platform,
  NativeSyntheticEvent,
  NativeScrollEvent,
  ListRenderItemInfo,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { colors, typography, spacing, borderRadius } from '../../theme';
import { Button } from '../ui/Button';

// ─── Slide data ─────────────────────────────────────────────────────────────

interface Slide {
  id: string;
  icon: keyof typeof Ionicons.glyphMap;
  iconColor: string;
  title: string;
  subtitle: string;
  steps?: string[];
}

const SLIDES: Slide[] = [
  {
    id: 'welcome',
    icon: 'calendar-outline',
    iconColor: colors.primary,
    title: 'Encontrá tu próximo turno',
    subtitle:
      'Con VINDA podés reservar turnos en gimnasios, peluquerías, nutricionistas y más — todo desde tu celular.',
  },
  {
    id: 'booking',
    icon: 'flash-outline',
    iconColor: colors.secondary,
    title: 'Reservá en segundos',
    subtitle: 'El proceso es simple:',
    steps: ['Buscá el servicio', 'Elegí fecha y horario', 'Confirmá tu turno'],
  },
  {
    id: 'allInOne',
    icon: 'apps-outline',
    iconColor: colors.primary,
    title: 'Todo en un lugar',
    subtitle:
      'Tus turnos, tus favoritos y tu historial siempre disponibles. Sin llamadas, sin esperas.',
  },
];

// ─── Props ───────────────────────────────────────────────────────────────────

interface OnboardingOverlayProps {
  visible: boolean;
  onDone: () => void;
}

// ─── Sub-component: single slide ─────────────────────────────────────────────

function SlideItem({ item, width }: { item: Slide; width: number }) {
  return (
    <View style={[styles.slide, { width }]}>
      <View style={styles.iconWrapper}>
        <Ionicons name={item.icon} size={72} color={item.iconColor} />
      </View>

      <Text style={styles.title}>{item.title}</Text>
      <Text style={styles.subtitle}>{item.subtitle}</Text>

      {item.steps && (
        <View style={styles.stepsContainer}>
          {item.steps.map((step, index) => (
            <View key={step} style={styles.stepRow}>
              <View style={styles.stepNumber}>
                <Text style={styles.stepNumberText}>{index + 1}</Text>
              </View>
              <Text style={styles.stepLabel}>{step}</Text>
            </View>
          ))}
        </View>
      )}
    </View>
  );
}

// ─── Main component ───────────────────────────────────────────────────────────

export function OnboardingOverlay({ visible, onDone }: OnboardingOverlayProps) {
  const { width } = useWindowDimensions();
  const [activeIndex, setActiveIndex] = useState(0);
  const flatListRef = useRef<FlatList<Slide>>(null);

  const isLast = activeIndex === SLIDES.length - 1;

  const handleScroll = (e: NativeSyntheticEvent<NativeScrollEvent>) => {
    const offsetX = e.nativeEvent.contentOffset.x;
    const index = Math.round(offsetX / width);
    if (index >= 0 && index < SLIDES.length) {
      setActiveIndex(index);
    }
  };

  const handleNext = () => {
    if (isLast) {
      onDone();
      return;
    }
    const nextIndex = activeIndex + 1;
    flatListRef.current?.scrollToIndex({ index: nextIndex, animated: true });
    setActiveIndex(nextIndex);
  };

  const renderItem = ({ item }: ListRenderItemInfo<Slide>) => (
    <SlideItem item={item} width={width} />
  );

  return (
    <Modal
      visible={visible}
      animationType="fade"
      transparent
      statusBarTranslucent
      onRequestClose={onDone}
    >
      <View style={styles.backdrop}>
        <View style={styles.sheet}>
          {/* Skip link */}
          <Pressable
            onPress={onDone}
            hitSlop={12}
            style={styles.skipWrapper}
            accessibilityRole="button"
            accessibilityLabel="Omitir introducción"
          >
            <Text style={styles.skipText}>Omitir</Text>
          </Pressable>

          {/* Slides */}
          <FlatList<Slide>
            ref={flatListRef}
            data={SLIDES}
            keyExtractor={(item) => item.id}
            renderItem={renderItem}
            horizontal
            pagingEnabled
            showsHorizontalScrollIndicator={false}
            onScroll={handleScroll}
            scrollEventThrottle={16}
            getItemLayout={(_, index) => ({
              length: width,
              offset: width * index,
              index,
            })}
            style={styles.flatList}
          />

          {/* Dot indicators */}
          <View style={styles.dotsRow} accessibilityRole="progressbar">
            {SLIDES.map((slide, index) => (
              <View
                key={slide.id}
                style={[styles.dot, index === activeIndex && styles.dotActive]}
              />
            ))}
          </View>

          {/* CTA button */}
          <View style={styles.buttonWrapper}>
            <Button
              title={isLast ? 'Empezar' : 'Siguiente'}
              onPress={handleNext}
              variant="primary"
              size="lg"
              fullWidth
            />
          </View>

          {/* iOS bottom safe area spacer */}
          {Platform.OS === 'ios' && <View style={styles.safeAreaSpacer} />}
        </View>
      </View>
    </Modal>
  );
}

// ─── Styles ───────────────────────────────────────────────────────────────────

const ICON_BG_SIZE = 120;

const styles = StyleSheet.create({
  backdrop: {
    flex: 1,
    backgroundColor: colors.overlay,
    justifyContent: 'flex-end',
  },
  sheet: {
    backgroundColor: colors.background,
    borderTopLeftRadius: borderRadius.xl,
    borderTopRightRadius: borderRadius.xl,
    paddingTop: spacing.xl,
    overflow: 'hidden',
    // Approximately 75% of screen height
    maxHeight: '80%',
  },
  skipWrapper: {
    alignSelf: 'flex-end',
    paddingHorizontal: spacing.xl,
    paddingVertical: spacing.sm,
    minHeight: 44,
    justifyContent: 'center',
  },
  skipText: {
    ...typography.bodySmall,
    color: colors.textSecondary,
  },
  flatList: {
    flexGrow: 0,
  },
  slide: {
    paddingHorizontal: spacing.xl,
    paddingTop: spacing.lg,
    paddingBottom: spacing.md,
    alignItems: 'center',
  },
  iconWrapper: {
    width: ICON_BG_SIZE,
    height: ICON_BG_SIZE,
    borderRadius: ICON_BG_SIZE / 2,
    backgroundColor: colors.backgroundSecondary,
    alignItems: 'center',
    justifyContent: 'center',
    marginBottom: spacing.xl,
  },
  title: {
    ...typography.h2,
    color: colors.text,
    textAlign: 'center',
    marginBottom: spacing.md,
  },
  subtitle: {
    ...typography.body,
    color: colors.textSecondary,
    textAlign: 'center',
    lineHeight: 24,
  },
  stepsContainer: {
    marginTop: spacing.xl,
    gap: spacing.md,
    width: '100%',
  },
  stepRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    backgroundColor: colors.backgroundSecondary,
    borderRadius: borderRadius.lg,
    paddingVertical: spacing.md,
    paddingHorizontal: spacing.lg,
  },
  stepNumber: {
    width: 28,
    height: 28,
    borderRadius: 14,
    backgroundColor: colors.primary,
    alignItems: 'center',
    justifyContent: 'center',
  },
  stepNumberText: {
    ...typography.caption,
    color: colors.textInverse,
    fontWeight: '700',
  },
  stepLabel: {
    ...typography.body,
    color: colors.text,
    flex: 1,
  },
  dotsRow: {
    flexDirection: 'row',
    justifyContent: 'center',
    alignItems: 'center',
    gap: spacing.sm,
    paddingVertical: spacing.lg,
  },
  dot: {
    width: 8,
    height: 8,
    borderRadius: 4,
    backgroundColor: colors.border,
  },
  dotActive: {
    width: 20,
    backgroundColor: colors.primary,
  },
  buttonWrapper: {
    paddingHorizontal: spacing.xl,
    paddingBottom: spacing.lg,
  },
  safeAreaSpacer: {
    height: spacing.lg,
  },
});
