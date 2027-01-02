package app.akaread.util.view

import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.IFlexible

/**
 * The top/bottom-of-group flags a grouped card list needs for [makeContainerShape]: true where
 * the neighboring adapter position isn't part of the same run (a header, a footer, or nothing).
 *
 * @param isMember returns whether a given adapter item belongs to this row's group -- usually a
 * simple `it is SomeItem` type check, but can be more specific (recents footer rows share a class
 * with real rows, so it also checks for a null manga id there).
 */
fun groupEdges(
    adapter: FlexibleAdapter<out IFlexible<*>>,
    position: Int,
    isMember: (IFlexible<*>?) -> Boolean,
): Pair<Boolean, Boolean> {
    val setTop = !isMember(adapter.getItem(position - 1))
    val setBottom = !isMember(adapter.getItem(position + 1))
    return setTop to setBottom
}
