import { TestBed } from '@angular/core/testing';
import { PhotoStrip } from './photo-strip';

describe('PhotoStrip', () => {
  it('emits the new order and does not move photos over the edge', async () => {
    const fixture = TestBed.createComponent(PhotoStrip);
    const photos = ['a', 'b', 'c'].map((id, position) => ({ id, position, width: 1, height: 1 }));
    fixture.componentRef.setInput('itemId', 'item');
    fixture.componentRef.setInput('photos', photos);
    const orders: string[][] = [];
    fixture.componentInstance.reordered.subscribe((order) => orders.push(order));
    await fixture.whenStable();
    const buttons = [...fixture.nativeElement.querySelectorAll('button')] as HTMLButtonElement[];

    expect(buttons[0].disabled).toBe(true);
    expect(buttons[5].disabled).toBe(true);
    buttons[1].click(); // first photo later
    buttons[4].click(); // last photo earlier

    expect(orders).toEqual([
      ['b', 'a', 'c'],
      ['a', 'c', 'b'],
    ]);
  });
});
