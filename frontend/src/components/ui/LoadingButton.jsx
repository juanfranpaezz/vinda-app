import React from 'react';
import Button from './Button';
import LoadingSpinner from './LoadingSpinner';

const LoadingButton = ({ loading, children, disabled, ...props }) => {
  return (
    <Button disabled={loading || disabled} {...props}>
      {loading && <LoadingSpinner size="sm" className="mr-2" />}
      {children}
    </Button>
  );
};

export default LoadingButton;

