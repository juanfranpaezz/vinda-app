import React, { forwardRef } from 'react';

const TimeLabels = forwardRef(({ onScroll, totalHeight, startHour = 0, endHour = 24 }, ref) => {
  const hourLabels = [];
  for (let h = startHour; h < endHour; h++) {
    hourLabels.push(`${String(h).padStart(2, '0')}:00`);
  }

  return (
    <div 
      className="calendar-time-labels" 
      ref={ref}
      onScroll={onScroll}
    >
      <div className="calendar-time-labels-inner" style={{ height: `${totalHeight}px` }}>
        {hourLabels.map((time) => (
          <div key={time} className="calendar-time-label">
            {time}
          </div>
        ))}
      </div>
    </div>
  );
});

TimeLabels.displayName = 'TimeLabels';

export default TimeLabels;

