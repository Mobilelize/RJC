import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;

public final class Lists {
    /** All elements in one number, in their order. */
    private static long sum(List<Integer> list) {
        long sum = list.size();
        for (int value : list) sum = sum * 31 + value;
        return sum;
    }

    private static void fill(List<Integer> list, int count) {
        for (int i = 0; i < count; i++) list.add(i * 7 % 5);
    }

    private static List<Integer> made(int count) {
        List<Integer> list = new ArrayList<>(count);
        fill(list, count);
        return list;
    }

    public static long basics(int x) {
        List<Integer> list = made(x);
        list.add(1, 40);
        list.addFirst(-1);
        list.addLast(-2);
        long result = list.get(0) + list.set(2, 9) + list.getFirst() + list.getLast();
        result = result * 31 + (list.isEmpty() ? 1 : 0) + (list.contains(40) ? 2 : 0) + list.indexOf(3) * 5 + list.lastIndexOf(3) * 7;
        list.remove(1);
        list.remove(Integer.valueOf(3));
        list.remove((Integer) 77);
        return result * 31 + sum(list) + list.hashCode();
    }

    public static long several(int x) {
        ArrayList<Integer> list = new ArrayList<>(made(x)), other = new ArrayList<>(List.of(1, 3, x));
        list.addAll(other);
        list.addAll(2, other);
        long result = sum(list);
        result += list.containsAll(other) ? 1000 : 0;
        result += list.equals(other) ? 5 : 6;
        list.removeAll(other);
        result = result * 31 + sum(list);
        list.addAll(other);
        list.retainAll(List.copyOf(other));
        list.ensureCapacity(100);
        list.trimToSize();
        return result * 31 + sum(list);
    }

    public static long functions(int x) {
        List<Integer> list = made(x);
        list.removeIf(value -> value == 2);
        list.replaceAll(value -> value * 3 - x);
        list.sort((a, b) -> b - a);
        long result = sum(list);
        list.sort(null);
        result = result * 31 + sum(list);
        list.sort(Integer::compare);
        list.replaceAll(Math::abs);
        Integer boxed = list.get(0);
        if (boxed > 1) boxed += x;
        result = result * 31 + boxed + sum(list);
        long[] total = {0};
        list.forEach(value -> total[0] = total[0] * 3 + value);
        return result + total[0];
    }

    public static long statics(int x) {
        List<Integer> list = made(x);
        Collections.reverse(list);
        long result = sum(list);
        Collections.swap(list, 0, 1);
        Collections.rotate(list, -3);
        Collections.replaceAll(list, 1, 11);
        result = result * 31 + sum(list) + Collections.max(list) * 3 + Collections.min(list) + Collections.frequency(list, 11);
        result += Collections.max(list, (a, b) -> b % 5 - a % 5);
        Collections.sort(list);
        result = result * 31 + Collections.binarySearch(list, 3) + Collections.binarySearch(list, 99) + (Collections.disjoint(list, List.of(100)) ? 1 : 0);
        Collections.fill(list, 4);
        return result * 31 + sum(list) + sum(Collections.nCopies(3, x)) + Collections.<Integer>emptyList().size();
    }

    public static long iterators(int x) {
        List<Integer> list = made(x);
        Iterator<Integer> one = list.iterator();
        long result = 0;
        while (one.hasNext()) {
            int value = one.next();
            if (value % 2 == 0) one.remove();
            result = result * 31 + value;
        }
        ListIterator<Integer> two = list.listIterator(1);
        while (two.hasNext()) {
            result = result * 31 + two.nextIndex() + two.previousIndex();
            int value = two.next();
            if (value == 3) two.add(33);
            else two.set(value + 1);
        }
        while (two.hasPrevious()) result = result * 31 + two.previous();
        return result + sum(list);
    }

    private static boolean same(List<Double> one, List<Double> two) { return one.equals(two); }

    public static long kinds(double x) {
        List<Double> doubles = new ArrayList<>(List.of(x, 0.0, -0.0, Double.NaN, -1.5));
        long result = doubles.hashCode() * 31L + doubles.indexOf(-0.0) + doubles.indexOf(Double.NaN);
        Collections.sort(doubles);
        for (double value : doubles) result = result * 31 + Double.doubleToLongBits(value);
        List<Long> longs = new ArrayList<>();
        for (int i = 0; i < 5; i++) longs.add((long) x * i << 33);
        List<Boolean> flags = List.of(true, false, x > 1);
        List<Character> chars = List.of('a', 'Z');
        List<Byte> bytes = List.of((byte) 3, (byte) -4);
        List<Short> shorts = List.of((short) 3, (short) -4);
        List<Float> floats = List.of(1.5f, (float) x);
        for (char value : chars) result = result * 31 + value;
        for (boolean value : flags) result = result * 31 + (value ? 1 : 0);
        return result + longs.hashCode() + flags.hashCode() + chars.hashCode() + bytes.hashCode() + shorts.hashCode() + floats.hashCode() + (same(doubles, new ArrayList<>(doubles)) ? 1 : 2);
    }

    public static long loops(int x) {
        List<Integer> list = made(x);
        long result = 0;
        outer:
        for (int a : list) {
            for (int b : list) {
                if (b == 4) continue outer;
                if (a == 3) break outer;
                result = result * 3 + a * b;
            }
        }
        for (long wide : List.of(x, 2)) result += wide;
        for (Integer boxed : made(3)) result = result * 31 + boxed;
        return result;
    }

    /** Each case ends with an exception, and native code gives the same one with the same message. */
    public static long wrong(int which, int x) {
        List<Integer> list = made(3), fixed = List.of(1, 2), longer = List.of(1, 2, 3), empty = new ArrayList<>();
        switch (which) {
            case 0: return list.get(x);
            case 1: return list.set(x, 1);
            case 2: list.add(x, 1); break;
            case 3: return list.remove(x);
            case 4: return empty.getFirst();
            case 5: return empty.removeLast();
            case 6: fixed.add(1); break;
            case 7: return fixed.get(x);
            case 8: return longer.get(x);
            case 9: longer.set(0, 1); break;
            case 10: return new ArrayList<Integer>(-x).size();
            case 11: for (int value : list) list.add(value); break;
            case 12: for (int value : list) if (value == 0) list.remove(0); break;
            case 13: for (int value : list) if (value == 2) list.remove(0); break;
            case 14: return Collections.max(empty);
            case 15: return Collections.nCopies(-x, 1).size();
            case 16: list.removeIf(value -> 1 / value > 0); break;
            case 17: { Iterator<Integer> it = list.iterator(); it.remove(); break; }
            case 18: { Iterator<Integer> it = empty.iterator(); return it.next(); }
            case 19: Collections.swap(list, 0, x); break;
            case 20: fixed.sort(null); break;
            case 21: Collections.reverse(fixed); break;
            case 22: { ListIterator<Integer> it = list.listIterator(x); return it.next(); }
            case 23: { Iterator<Integer> it = longer.iterator(); it.next(); it.remove(); break; }
            case 24: list.addAll(x, fixed); break;
            case 25: { Iterator<Integer> it = list.iterator(); it.next(); it.remove(); it.remove(); break; }
            default: return -1;
        }
        return sum(list);
    }
}
