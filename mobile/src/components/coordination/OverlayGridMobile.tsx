import React from 'react';
import { View, Text, ScrollView, Pressable, StyleSheet } from 'react-native';
import type { OvDayDTO, OvResponseDTO } from '../../types/api';
import { colors, typography, spacing } from '../../theme';

function fmtTime(t: string | undefined) {
  if (!t) return '';
  return String(t).slice(0, 5);
}

function cellColor(status: string) {
  if (status === 'FREE') return '#d1fae5';
  if (status === 'FLEXIBLE') return '#fef9c3';
  return '#fecdd3';
}

export type SlotPressPayload = {
  date: string;
  startTime: string;
  endTime: string;
  status: string;
};

type Props = {
  overlay: OvResponseDTO;
  onSlotPress?: (p: SlotPressPayload) => void;
  readOnly?: boolean;
};

/**
 * Grid horizontal (días) × vertical (slots 30 min). Colores alineados con web.
 */
export function OverlayGridMobile({ overlay, onSlotPress, readOnly }: Props) {
  const days = overlay.days ?? [];
  if (!days.length) return null;
  const rowCount = days[0]?.slots?.length ?? 0;
  const timeLabels = days[0]?.slots ?? [];

  return (
    <View style={styles.wrap}>
      <Text style={styles.legend}>
        Verde = libre · Amarillo = flexible · Rojo = ocupado fijo
      </Text>
      <ScrollView horizontal showsHorizontalScrollIndicator nestedScrollEnabled>
        <View>
          <View style={[styles.row, styles.headerRow]}>
            <View style={styles.corner} />
            {days.map((d: OvDayDTO) => (
              <View key={d.date} style={styles.dayHead}>
                <Text style={styles.dayHeadText} numberOfLines={1}>
                  {d.date}
                </Text>
              </View>
            ))}
          </View>
          {Array.from({ length: rowCount }).map((_, ri) => (
            <View key={ri} style={styles.row}>
              <View style={styles.timeCell}>
                <Text style={styles.timeText}>{fmtTime(timeLabels[ri]?.startTime)}</Text>
              </View>
              {days.map((d: OvDayDTO) => {
                const slot = d.slots[ri];
                if (!slot) return <View key={`${d.date}-${ri}`} style={styles.cell} />;
                const disabled = readOnly || slot.status === 'BUSY';
                return (
                  <Pressable
                    key={`${d.date}-${ri}`}
                    disabled={disabled}
                    onPress={() =>
                      onSlotPress?.({
                        date: d.date,
                        startTime: slot.startTime,
                        endTime: slot.endTime,
                        status: slot.status,
                      })
                    }
                    style={({ pressed }) => [
                      styles.cell,
                      { backgroundColor: cellColor(slot.status) },
                      pressed && !disabled && styles.cellPressed,
                      disabled && styles.cellDisabled,
                    ]}
                  >
                    <Text style={styles.cellGlyph}>
                      {slot.status === 'FREE' ? '·' : slot.status === 'FLEXIBLE' ? '~' : '×'}
                    </Text>
                  </Pressable>
                );
              })}
            </View>
          ))}
        </View>
      </ScrollView>
    </View>
  );
}

const CELL = 32;

const styles = StyleSheet.create({
  wrap: { marginTop: spacing.sm },
  legend: { ...typography.caption, color: colors.textSecondary, marginBottom: spacing.sm },
  row: { flexDirection: 'row', alignItems: 'stretch' },
  headerRow: { marginBottom: 2 },
  corner: { width: 44, minHeight: 28 },
  dayHead: {
    width: CELL + 4,
    paddingVertical: 4,
    justifyContent: 'center',
    alignItems: 'center',
    backgroundColor: colors.backgroundSecondary,
    marginHorizontal: 1,
    borderRadius: 4,
  },
  dayHeadText: { fontSize: 9, fontWeight: '700', color: colors.text },
  timeCell: {
    width: 44,
    justifyContent: 'center',
    paddingRight: 4,
  },
  timeText: { fontSize: 10, color: colors.textSecondary },
  cell: {
    width: CELL,
    height: 28,
    margin: 1,
    borderRadius: 4,
    justifyContent: 'center',
    alignItems: 'center',
  },
  cellPressed: { opacity: 0.75 },
  cellDisabled: { opacity: 0.85 },
  cellGlyph: { fontSize: 12, fontWeight: '800', color: colors.text },
});
