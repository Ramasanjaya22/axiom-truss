package io.github.ramasanjaya22.axiomtruss.content

import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import io.github.ramasanjaya22.axiomtruss.core.Member
import io.github.ramasanjaya22.axiomtruss.core.Vec3
import io.github.ramasanjaya22.axiomtruss.render.GREY
import io.github.ramasanjaya22.axiomtruss.render.Rgb
import io.github.ramasanjaya22.axiomtruss.render.heat
import io.github.ramasanjaya22.axiomtruss.render.segment
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Model metres to volume metres: the 8 m bridge becomes 96 cm. */
private const val SCALE = 0.12

/** The deck sits below the middle of the volume. */
private const val DECK_Y = -0.10

/** Drawn thickness of a member of the original area. */
private const val MEMBER_THICKNESS = 0.012
private const val BASE_AREA = 1.2e-3

/** Extra room around a member so it can be hit by a tap. */
private const val HIT_THICKNESS = 0.03f

private const val HEAT_STEPS = 16
private const val NAME_PREFIX = "member:"

fun toVolume(p: Vec3) = Vec3(p.x * SCALE, p.y * SCALE + DECK_Y, p.z * SCALE)

private fun Vec3.toVector3() = Vector3(x.toFloat(), y.toFloat(), z.toFloat())

/** Member id of a tapped entity, or null if it is not a member. */
fun memberIdOf(entity: Entity): Int? = entity.getName().removePrefix(NAME_PREFIX).toIntOrNull()

/** Glue between [BridgeState] and the entity tree. Call [show] on every state change. */
class BridgeScene {
    val root = Entity()

    private val meshes = mutableMapOf<Vector3, MeshResource>()
    private val materials = mutableMapOf<Rgb, Material>()
    private val members = mutableMapOf<Member, Entity>()
    private val arrows = mutableListOf<Entity>()
    private val physics by lazy { PhysicsMaterialResource() }

    private fun box(size: Vector3) = meshes.getOrPut(size) { MeshResource.createBox(size, 0f) }

    private fun paint(colour: Rgb): Material =
        materials.getOrPut(colour) {
            UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(colour.r, colour.g, colour.b, 1f))
            }
        }

    /** A box of [thickness] stretched from [a] to [b], both already in volume space. */
    private fun bar(a: Vec3, b: Vec3, thickness: Float, colour: Rgb): Entity {
        val s = segment(a, b)
        val size = Vector3(s.length.toFloat(), thickness, thickness)
        return Entity().apply {
            val q = s.rotation
            components.set(
                TransformComponent(
                    s.centre.toVector3(),
                    Quat(q.x.toFloat(), q.y.toFloat(), q.z.toFloat(), q.w.toFloat()),
                    Vector3(1f, 1f, 1f),
                )
            )
            components.set(ModelComponent(box(size), paint(colour)))
        }
    }

    private fun place(entity: Entity, at: Vec3) {
        entity.components[TransformComponent::class.java]?.setPosition(at.toVector3())
    }

    /** Parts that never change: the floor grid and one ball per node. */
    fun build(state: BridgeState) {
        val floor = DECK_Y - 0.03
        val grid = Rgb(0.16f, 0.18f, 0.21f)
        for (i in -4..4) {
            root.addChild(bar(Vec3(i * 0.14, floor, -0.21), Vec3(i * 0.14, floor, 0.21), 0.002f, grid))
        }
        for (i in -3..3) {
            root.addChild(bar(Vec3(-0.56, floor, i * 0.07), Vec3(0.56, floor, i * 0.07), 0.002f, grid))
        }
        val ball = MeshResource.createSphere(0.011f)
        for (node in state.truss.nodes) {
            root.addChild(
                Entity().apply {
                    components.set(ModelComponent(ball, paint(GREY)))
                    place(this, toVolume(node.pos))
                }
            )
        }
    }

    fun show(state: BridgeState) {
        val gone = members.keys - state.truss.members.toSet()
        for (member in gone) members.remove(member)?.let { remove(it) }

        val utilization = state.report.members.associate { it.id to it.utilization }
        for (member in state.truss.members) {
            val entity = members.getOrPut(member) { newMember(state, member) }
            // A collapsed structure has no forces to show, so it turns fully red.
            val u = if (state.report.collapsed) 1.0 else utilization.getValue(member.id)
            val colour = heat((u * HEAT_STEPS).roundToInt().toDouble() / HEAT_STEPS)
            val s = segment(toVolume(state.truss.node(member.a).pos), toVolume(state.truss.node(member.b).pos))
            val t = thickness(member)
            entity.components.set(ModelComponent(box(Vector3(s.length.toFloat(), t, t)), paint(colour)))
        }

        if (arrows.isEmpty()) {
            for (id in state.loads.keys) {
                val tip = toVolume(state.truss.node(id).pos) + Vec3(0.0, 0.016, 0.0)
                val white = Rgb(0.92f, 0.94f, 0.96f)
                arrows += bar(tip + Vec3(0.0, 0.09, 0.0), tip, 0.004f, white)
                arrows += bar(tip + Vec3(-0.014, 0.022, 0.0), tip, 0.004f, white)
                arrows += bar(tip + Vec3(0.014, 0.022, 0.0), tip, 0.004f, white)
            }
            arrows.forEach { root.addChild(it) }
        }
    }

    private fun thickness(member: Member) = (MEMBER_THICKNESS * sqrt(member.area / BASE_AREA)).toFloat()

    private fun newMember(state: BridgeState, member: Member): Entity {
        val a = toVolume(state.truss.node(member.a).pos)
        val b = toVolume(state.truss.node(member.b).pos)
        val entity = bar(a, b, thickness(member), GREY)
        entity.setName("$NAME_PREFIX${member.id}")
        val hit = Vector3(segment(a, b).length.toFloat() * 0.8f, HIT_THICKNESS, HIT_THICKNESS)
        entity.components.set(InteractableComponent())
        entity.components.set(
            CollisionComponent(
                collisionShape = listOf(ShapeResource.createBox(hit)),
                physicsMaterial = physics,
            )
        )
        root.addChild(entity)
        return entity
    }

    private fun remove(entity: Entity) {
        entity.removeFromParent()
        entity.destroy(true)
    }
}
