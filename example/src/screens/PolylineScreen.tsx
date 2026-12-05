import { NaverMapPolylineOverlay } from '@mj-studio/react-native-naver-map';
import React, { useState } from 'react';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Btn } from '../component/components';
import { Header } from '../components/Header';
import { ScreenLayout } from '../components/ScreenLayout';

const Camera = { latitude: 33.39530773, longitude: 126.54656715029, zoom: 14 };
const LongitudeOffset = 0.015;
const Coords = [-LongitudeOffset, LongitudeOffset].map((offset) => ({
  latitude: Camera.latitude,
  longitude: Camera.longitude + offset,
}));
const DashPattern = [24, 20];

export const PolylineScreen = ({ onBack }: { onBack: () => void }) => {
  const [isDashed, setIsDashed] = useState(false);

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: '#000' }}>
      <Header title={'Polyline Overlay'} onBack={onBack} />
      <ScreenLayout
        mapProps={{ initialCamera: Camera, mapType: 'None' }}
        controls={
          <Btn
            title={isDashed ? 'Clear dash pattern' : 'Apply dash pattern'}
            onPress={() => setIsDashed(!isDashed)}
          />
        }
      >
        <NaverMapPolylineOverlay
          color={'#ff00ff'}
          coords={Coords}
          width={6}
          capType={'Butt'}
          pattern={isDashed ? DashPattern : undefined}
        />
      </ScreenLayout>
    </SafeAreaView>
  );
};
