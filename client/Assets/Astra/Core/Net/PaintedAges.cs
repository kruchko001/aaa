using System.Collections.Generic;
using System.Linq;
using Astra.Rules;

namespace Astra.Net
{
    /// <summary>Which age each level of a building or of troops belongs to, for the pictures: there is one for every age, not for every level.</summary>
    public static class PaintedAges
    {
        public static Dictionary<string, int[]> Of(Content c)
        {
            Dictionary<string, int[]> all = new();
            foreach (Content.BuildingDef b in c.buildings) all["building/" + b.id] = b.levels.Select(l => l.era).ToArray();
            foreach (Content.UnitDef u in c.units) all["unit/" + u.id] = u.levels.Select(l => l.era).ToArray();
            return all;
        }
    }
}
